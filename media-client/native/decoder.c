/* Worker-owned MP4 decoder. Only the cancellation flag is touched off-worker. */
#include <jni.h>
#include <errno.h>
#include <limits.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/channel_layout.h>
#include <libavutil/error.h>
#include <libavutil/mathematics.h>
#include <libavutil/mem.h>
#include <libavutil/time.h>
#include <libswresample/swresample.h>
#include <libswscale/swscale.h>

enum {
    WIDTH = 720, HEIGHT = 1280, IMAGE_BYTES = WIDTH * HEIGHT * 4,
    SAMPLE_HZ = 48000, SAMPLE_BYTES = 4,
    MAX_SECONDS = 300, MAX_FRAMES = MAX_SECONDS * 120,
    MAX_FILE = 64 * 1024 * 1024, MAX_PIXELS = 16777216,
    MAX_CHANNELS = 8, MAX_SAMPLES = 192000, MAX_PACKETS = 300000
};

typedef struct {
    AVIOContext *file;
    AVFormatContext *format;
    AVCodecContext *codec;
    AVStream *stream;
    AVPacket *packet;
    int flushing, packets, frames;
} Track;

typedef struct {
    atomic_int cancelled;
    int64_t deadline;
    Track video, audio;
    AVRational rate;
    int64_t origin_us, serial, limit;
    int finished;
    AVFrame *current, *future, *sound;
    int64_t future_at, end_at;
    int video_end;
    struct SwsContext *scale;
    uint8_t *scaled;
    SwrContext *resample;
    AVChannelLayout channels;
    int audio_rate, audio_format, audio_end;
    int64_t block_start, block_end;
    uint8_t *block;
    uint8_t pcm[SAMPLE_HZ * SAMPLE_BYTES];
} Decoder;

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)vm;
    (void)reserved;
    /* av_max_alloc affects this copy of avutil. Set it before either hand starts. */
    av_max_alloc(MAX_FILE);
    return JNI_VERSION_1_8;
}

static int interrupted(void *opaque) {
    Decoder *d = opaque;
    return atomic_load(&d->cancelled) || av_gettime_relative() >= d->deadline;
}

static void fail(JNIEnv *env, Decoder *d, const char *reason) {
    if ((*env)->ExceptionCheck(env)) return;
    const char *type = "java/io/IOException";
    if (d && atomic_load(&d->cancelled)) {
        type = "java/io/InterruptedIOException";
        reason = "media_mp4_cancelled";
    } else if (d && interrupted(d)) {
        reason = "media_mp4_decoder_timeout";
    }
    jclass ex = (*env)->FindClass(env, type);
    if (ex) (*env)->ThrowNew(env, ex, reason);
}

static void free_track(Track *t) {
    av_packet_free(&t->packet);
    avcodec_free_context(&t->codec);
    avformat_close_input(&t->format);
    avio_closep(&t->file);
}

static void release(Decoder *d) {
    if (!d) return;
    av_frame_free(&d->current);
    av_frame_free(&d->future);
    av_frame_free(&d->sound);
    sws_freeContext(d->scale);
    av_free(d->scaled);
    swr_free(&d->resample);
    av_channel_layout_uninit(&d->channels);
    av_free(d->block);
    free_track(&d->audio);
    free_track(&d->video);
    av_free(d);
}

/* MOV is given the already-open file. Even local auxiliary paths are forbidden. */
static int deny_open(AVFormatContext *ctx, AVIOContext **io, const char *url,
                     int flags, AVDictionary **options) {
    (void)ctx; (void)io; (void)url; (void)flags; (void)options;
    return AVERROR(EACCES);
}

static int open_mov(Decoder *d, Track *t, const char *path) {
    const AVInputFormat *mov = av_find_input_format("mov");
    AVIOInterruptCB interrupt = { interrupted, d };
    AVDictionary *opts = NULL;
    if (!mov) return AVERROR_DEMUXER_NOT_FOUND;
    int err = av_dict_set(&opts, "protocol_whitelist", "file", 0);
    if (err >= 0) err = avio_open2(&t->file, path, AVIO_FLAG_READ, &interrupt, &opts);
    av_dict_free(&opts);
    if (err < 0) return err;
    int64_t size = avio_size(t->file);
    if (size < 12 || size > MAX_FILE) return AVERROR(EFBIG);
    t->format = avformat_alloc_context();
    if (!t->format) return AVERROR(ENOMEM);
    t->format->pb = t->file;
    t->format->flags |= AVFMT_FLAG_CUSTOM_IO;
    t->format->interrupt_callback = interrupt;
    t->format->io_open = deny_open;
    t->format->max_streams = 16;
    err = av_dict_set(&opts, "enable_drefs", "0", 0);
    if (err >= 0) err = av_dict_set(&opts, "use_absolute_path", "0", 0);
    if (err >= 0) err = av_dict_set(&opts, "protocol_whitelist", "file", 0);
    if (err >= 0) err = avformat_open_input(&t->format, path, mov, &opts);
    av_dict_free(&opts);
    return err;
}

static AVStream *first_stream(AVFormatContext *format, enum AVMediaType type) {
    for (unsigned i = 0; i < format->nb_streams; i++) {
        AVStream *st = format->streams[i];
        if (st->codecpar->codec_type == type && !(st->disposition & AV_DISPOSITION_ATTACHED_PIC))
            return st;
    }
    return NULL;
}

static int open_codec(Track *t, enum AVMediaType type) {
    AVStream *st = t->stream = first_stream(t->format, type);
    if (!st || st->time_base.num <= 0 || st->time_base.den <= 0) return AVERROR_INVALIDDATA;
    for (unsigned i = 0; i < t->format->nb_streams; i++)
        if (t->format->streams[i] != st) t->format->streams[i]->discard = AVDISCARD_ALL;
    const AVCodecParameters *p = st->codecpar;
    if (p->width < 0 || p->height < 0 || (int64_t)p->width * p->height > MAX_PIXELS ||
        p->ch_layout.nb_channels > MAX_CHANNELS) return AVERROR_INVALIDDATA;
    const AVCodec *codec = avcodec_find_decoder(p->codec_id);
    if (!codec) return AVERROR_DECODER_NOT_FOUND;
    t->codec = avcodec_alloc_context3(codec);
    t->packet = av_packet_alloc();
    if (!t->codec || !t->packet) return AVERROR(ENOMEM);
    int err = avcodec_parameters_to_context(t->codec, p);
    if (err < 0) return err;
    t->codec->max_pixels = MAX_PIXELS;
    t->codec->pkt_timebase = st->time_base;
    t->codec->err_recognition = AV_EF_EXPLODE;
    return avcodec_open2(t->codec, codec, NULL);
}

/* Pull only one decoded frame. Independent file cursors keep even badly
 * interleaved streams from building up a packet queue in either direction. */
static int pull(Decoder *d, Track *t, AVFrame *frame) {
    for (;;) {
        if (interrupted(d)) return AVERROR_EXIT;
        int err = avcodec_receive_frame(t->codec, frame);
        if (err == 0) {
            int max_frames = t == &d->video ? MAX_FRAMES : MAX_PACKETS;
            if (++t->frames > max_frames || (frame->flags & AV_FRAME_FLAG_CORRUPT))
                return AVERROR_INVALIDDATA;
            return 1;
        }
        if (err == AVERROR_EOF) return 0;
        if (err != AVERROR(EAGAIN) || t->flushing) return err;
        for (;;) {
            if (interrupted(d) || ++t->packets > MAX_PACKETS) return AVERROR_EXIT;
            err = av_read_frame(t->format, t->packet);
            if (err == AVERROR_EOF) {
                if (t->file->error < 0 && t->file->error != AVERROR_EOF) return t->file->error;
                t->flushing = 1;
                err = avcodec_send_packet(t->codec, NULL);
                break;
            }
            if (err < 0) return err;
            int selected = t->packet->stream_index == t->stream->index && t->packet->size > 0;
            if (selected) err = avcodec_send_packet(t->codec, t->packet);
            av_packet_unref(t->packet);
            if (selected) break;
        }
        if (err < 0) return err;
    }
}

static int64_t timestamp_us(Track *t, int64_t value) {
    if (value == AV_NOPTS_VALUE) return AV_NOPTS_VALUE;
    int64_t us = av_rescale_q(value, t->stream->time_base, AV_TIME_BASE_Q);
    return us < -86400LL * AV_TIME_BASE || us > 86400LL * AV_TIME_BASE ? AV_NOPTS_VALUE : us;
}

/* Quantize absolute source PTS just once, like fps=start_time=0. Hold the
 * preceding frame over VFR gaps and drop frames mapping to the same tick. */
static int video_at(Decoder *d) {
    while (!d->video_end) {
        if (!d->future->data[0]) {
            int ret = pull(d, &d->video, d->future);
            if (ret < 0) return ret;
            if (!ret) {
                d->video_end = 1;
                break;
            }
            int64_t us = timestamp_us(&d->video, d->future->best_effort_timestamp);
            d->future_at = us == AV_NOPTS_VALUE ? d->end_at :
                av_rescale_q(us - d->origin_us, AV_TIME_BASE_Q, av_inv_q(d->rate));
        }
        if (d->current->data[0] && d->future_at > d->serial) break;
        av_frame_unref(d->current);
        av_frame_move_ref(d->current, d->future);
        int64_t duration = timestamp_us(&d->video, d->current->duration);
        d->end_at = d->future_at + (duration > 0 ?
            FFMAX(1, av_rescale_q(duration, AV_TIME_BASE_Q, av_inv_q(d->rate))) : 1);
    }
    if (!d->current->data[0]) return AVERROR_INVALIDDATA;
    return !d->video_end || d->serial < d->end_at;
}

static int render(Decoder *d, uint8_t *rgba) {
    AVFrame *f = d->current;
    if (f->width < 1 || f->height < 1 || f->width > 32768 || f->height > 32768 ||
        (int64_t)f->width * f->height > MAX_PIXELS)
        return AVERROR_INVALIDDATA;
    /* The columns of the MOV display matrix describe the source axes in
     * destination coordinates. This also handles mirrored phone cameras. */
    const AVCodecParameters *par = d->video.stream->codecpar;
    const AVPacketSideData *side = av_packet_side_data_get(par->coded_side_data,
        par->nb_coded_side_data, AV_PKT_DATA_DISPLAYMATRIX);
    const AVFrameSideData *frame_side = av_frame_get_side_data(f, AV_FRAME_DATA_DISPLAYMATRIX);
    int32_t m[9] = { 1,0,0, 0,1,0, 0,0,1 };
    if (frame_side && frame_side->size >= sizeof(m)) memcpy(m, frame_side->data, sizeof(m));
    else if (side && side->size >= sizeof(m)) memcpy(m, side->data, sizeof(m));
    int transpose = llabs((int64_t)m[1]) > llabs((int64_t)m[0]);
    int flip_x = (transpose ? m[3] : m[0]) < 0;
    int flip_y = (transpose ? m[1] : m[4]) < 0;
    int max_w = transpose ? HEIGHT : WIDTH, max_h = transpose ? WIDTH : HEIGHT;
    AVRational sar = f->sample_aspect_ratio;
    if (sar.num <= 0 || sar.den <= 0) sar = (AVRational){1, 1};
    int64_t x = (int64_t)f->width * sar.num, y = (int64_t)f->height * sar.den;
    int w = max_w, h = max_h;
    if (x * max_h > y * max_w) h = FFMAX(2, (int)av_rescale(max_w, y, x) & ~1);
    else w = FFMAX(2, (int)av_rescale(max_h, x, y) & ~1);
    d->scale = sws_getCachedContext(d->scale, f->width, f->height, f->format,
        w, h, AV_PIX_FMT_RGBA, SWS_BILINEAR, NULL, NULL, NULL);
    if (!d->scale) return AVERROR_INVALIDDATA;
    int cs = f->colorspace == AVCOL_SPC_BT709 ? SWS_CS_ITU709 :
             f->colorspace == AVCOL_SPC_BT2020_NCL ? SWS_CS_BT2020 : SWS_CS_DEFAULT;
    const int *coeff = sws_getCoefficients(cs);
    sws_setColorspaceDetails(d->scale, coeff, f->color_range == AVCOL_RANGE_JPEG,
                             coeff, 1, 0, 1 << 16, 1 << 16);
    int direct = !transpose && !flip_x && !flip_y && w == WIDTH && h == HEIGHT;
    int stride = (w * 4 + 31) & ~31;
    uint8_t *planes[4] = { direct ? rgba : d->scaled, NULL, NULL, NULL };
    int strides[4] = { stride, 0, 0, 0 };
    if (sws_scale(d->scale, (const uint8_t *const *)f->data, f->linesize, 0, f->height,
                  planes, strides) != h) return AVERROR_INVALIDDATA;
    if (direct) return 0;
    int out_w = transpose ? h : w, out_h = transpose ? w : h;
    int left = (WIDTH - out_w) / 2, top = (HEIGHT - out_h) / 2;
    uint32_t *dst = (uint32_t *)rgba;
    if (left || top)
        for (int i = 0; i < WIDTH * HEIGHT; i++) dst[i] = UINT32_C(0xff000000);
    for (int row = 0; row < h; row++) {
        const uint32_t *src = (const uint32_t *)(d->scaled + row * stride);
        if (!transpose && !flip_x) {
            memcpy(dst + (top + (flip_y ? h-1-row : row)) * WIDTH + left, src, (size_t)w * 4);
            continue;
        }
        for (int col = 0; col < w; col++) {
            int dx = transpose ? row : col, dy = transpose ? col : row;
            if (flip_x) dx = out_w - 1 - dx;
            if (flip_y) dy = out_h - 1 - dy;
            dst[(top + dy) * WIDTH + left + dx] = src[col];
        }
    }
    return 0;
}

static int prepare_audio(Decoder *d, const AVFrame *f) {
    if (f->sample_rate < 8000 || f->sample_rate > 384000 || f->nb_samples <= 0 ||
        f->nb_samples > MAX_SAMPLES || !av_channel_layout_check(&f->ch_layout) ||
        f->ch_layout.nb_channels > MAX_CHANNELS) return AVERROR_INVALIDDATA;
    if (d->resample) {
        /* Don't interpret a format change using stale plane sizes. */
        if (d->audio_rate != f->sample_rate || d->audio_format != f->format ||
            av_channel_layout_compare(&d->channels, &f->ch_layout) != 0)
            return AVERROR_INVALIDDATA;
        return 0;
    }
    AVChannelLayout stereo = AV_CHANNEL_LAYOUT_STEREO;
    d->audio_rate = f->sample_rate;
    d->audio_format = f->format;
    int err = av_channel_layout_copy(&d->channels, &f->ch_layout);
    if (err < 0) return err;
    err = swr_alloc_set_opts2(&d->resample, &stereo, AV_SAMPLE_FMT_S16, SAMPLE_HZ,
                              &d->channels, f->format, f->sample_rate, 0, NULL);
    if (err < 0) return err;
    return swr_init(d->resample);
}

/* Keep a single converted block with absolute sample bounds. Holes stay silent,
 * overlaps are trimmed, and resampler latency isn't counted as a timestamp gap. */
static int next_block(Decoder *d) {
    int n = 0;
    do {
        int64_t start = d->block_end;
        int got = d->audio_end ? 0 : pull(d, &d->audio, d->sound);
        if (got < 0) return got;
        if (got) {
            AVFrame *f = d->sound;
            int err = prepare_audio(d, f);
            if (err < 0) return err;
            int needed = swr_get_out_samples(d->resample, f->nb_samples);
            if (needed < 0 || needed > MAX_SAMPLES) return AVERROR_INVALIDDATA;
            int64_t us = timestamp_us(&d->audio, f->best_effort_timestamp);
            if (us != AV_NOPTS_VALUE) {
                int64_t pts = av_rescale(us - d->origin_us, SAMPLE_HZ, AV_TIME_BASE)
                            - swr_get_delay(d->resample, SAMPLE_HZ);
                if (llabs(pts - start) > 1) start = pts;
            }
            n = swr_convert(d->resample, &d->block, MAX_SAMPLES,
                            (const uint8_t *const *)f->extended_data, f->nb_samples);
            av_frame_unref(f);
        } else {
            d->audio_end = 1;
            if (!d->resample) return 0;
            n = swr_convert(d->resample, &d->block, MAX_SAMPLES, NULL, 0);
            if (n == 0) {
                swr_free(&d->resample);
                return 0;
            }
        }
        if (n < 0) return n;
        d->block_start = start;
        d->block_end = start + n;
    } while (!n);
    return 1;
}

static int audio_slice(Decoder *d, int64_t first, int64_t last) {
    memset(d->pcm, 0, (size_t)(last - first) * SAMPLE_BYTES);
    if (!d->audio.stream) return 0;
    int64_t cursor = first;
    while (cursor < last) {
        if (d->block_end <= cursor) {
            int got = next_block(d);
            if (got <= 0) return got;
        }
        if (d->block_start >= last) break;
        cursor = FFMAX(cursor, d->block_start);
        int64_t end = FFMIN(last, d->block_end);
        if (end > cursor) {
            memcpy(d->pcm + (cursor - first) * SAMPLE_BYTES,
                   d->block + (cursor - d->block_start) * SAMPLE_BYTES,
                   (size_t)(end - cursor) * SAMPLE_BYTES);
            cursor = end;
        }
    }
    return 0;
}

static int start(Decoder *d, const char *path) {
    int err = open_mov(d, &d->video, path);
    if (err < 0) return err;
    err = open_codec(&d->video, AVMEDIA_TYPE_VIDEO);
    if (err < 0) return err;
    AVStream *video = d->video.stream;
    AVRational rate = video->avg_frame_rate;
    if (rate.num <= 0 || rate.den <= 0)
        rate = av_guess_frame_rate(d->video.format, video, NULL);
    /* A single Java PCM slice may hold at most one second. */
    if (rate.den < 1 || rate.num < rate.den || rate.num > 1000000 ||
        rate.den > 1000000 || rate.num > 120LL * rate.den) rate = (AVRational){20, 1};
    d->rate = rate;
    d->limit = av_rescale_rnd(MAX_SECONDS, rate.num, rate.den, AV_ROUND_UP);
    d->origin_us = timestamp_us(&d->video, video->start_time);
    if (first_stream(d->video.format, AVMEDIA_TYPE_AUDIO)) {
        err = open_mov(d, &d->audio, path);
        if (err < 0) return err;
        err = open_codec(&d->audio, AVMEDIA_TYPE_AUDIO);
        if (err < 0) return err;
        int64_t audio_start = timestamp_us(&d->audio, d->audio.stream->start_time);
        if (audio_start != AV_NOPTS_VALUE &&
            (d->origin_us == AV_NOPTS_VALUE || audio_start < d->origin_us))
            d->origin_us = audio_start;
        d->block = av_malloc(MAX_SAMPLES * SAMPLE_BYTES);
        d->sound = av_frame_alloc();
        if (!d->block || !d->sound) return AVERROR(ENOMEM);
    }
    if (d->origin_us == AV_NOPTS_VALUE) d->origin_us = 0;
    d->current = av_frame_alloc();
    d->future = av_frame_alloc();
    /* Width is rounded up to 32 bytes for SIMD writes even on narrow videos. */
    d->scaled = av_malloc(IMAGE_BYTES + HEIGHT * 32 + AV_INPUT_BUFFER_PADDING_SIZE);
    if (!d->current || !d->future || !d->scaled) return AVERROR(ENOMEM);
    return 0;
}

JNIEXPORT jlong JNICALL Java_me_skywars2_media_client_Mp4Decoder_openNative(
        JNIEnv *env, jclass type, jbyteArray filename, jintArray rate) {
    (void)type;
    jsize n = filename ? (*env)->GetArrayLength(env, filename) : 0;
    if (n <= 0 || n > 131072 || !rate || (*env)->GetArrayLength(env, rate) != 2) {
        fail(env, NULL, "media_mp4_source");
        return 0;
    }
    char *path = av_malloc((size_t)n + 1);
    Decoder *d = av_mallocz(sizeof(*d));
    if (!path || !d) {
        av_free(path); av_free(d);
        fail(env, NULL, "media_mp4_memory");
        return 0;
    }
    atomic_init(&d->cancelled, 0);
    d->deadline = av_gettime_relative() + 10LL * AV_TIME_BASE;
    (*env)->GetByteArrayRegion(env, filename, 0, n, (jbyte *)path);
    path[n] = 0;
    int err = (*env)->ExceptionCheck(env) || memchr(path, 0, n)
              ? AVERROR(EINVAL) : start(d, path);
    av_free(path);
    if (err < 0 || interrupted(d)) {
        fail(env, d, err == AVERROR(EFBIG) ? "media_mp4_size" : "media_mp4_unsupported");
        release(d);
        return 0;
    }
    jint result[2] = {d->rate.num, d->rate.den};
    (*env)->SetIntArrayRegion(env, rate, 0, 2, result);
    if ((*env)->ExceptionCheck(env)) {
        release(d);
        return 0;
    }
    return (jlong)(intptr_t)d;
}

JNIEXPORT jboolean JNICALL Java_me_skywars2_media_client_Mp4Decoder_nextNative(
        JNIEnv *env, jclass type, jlong handle, jobject image, jbyteArray pcm) {
    (void)type;
    Decoder *d = (Decoder *)(intptr_t)handle;
    if (!d || d->finished || d->serial >= d->limit) return JNI_FALSE;
    d->deadline = av_gettime_relative() + 5LL * AV_TIME_BASE;
    /* Identical floor boundaries to MediaRate.samples(), including 30000/1001. */
    int64_t factor = (int64_t)SAMPLE_HZ * d->rate.den;
    int64_t first = d->serial * factor / d->rate.num;
    int64_t last = (d->serial + 1) * factor / d->rate.num;
    jsize bytes = (jsize)((last - first) * SAMPLE_BYTES);
    uint8_t *rgba = image ? (*env)->GetDirectBufferAddress(env, image) : NULL;
    if (!rgba || (*env)->GetDirectBufferCapacity(env, image) < IMAGE_BYTES ||
        ((uintptr_t)rgba & 3) || !pcm || (*env)->GetArrayLength(env, pcm) != bytes) {
        fail(env, d, "media_mp4_buffer");
        return JNI_FALSE;
    }
    int got = video_at(d);
    if (got == 0) {
        d->finished = 1;
        return JNI_FALSE;
    }
    if (got < 0 || interrupted(d) || render(d, rgba) < 0) {
        fail(env, d, "media_mp4_video_frame");
        return JNI_FALSE;
    }
    if (audio_slice(d, first, last) < 0 || interrupted(d)) {
        fail(env, d, "media_mp4_pcm_frame");
        return JNI_FALSE;
    }
    (*env)->SetByteArrayRegion(env, pcm, 0, bytes, (const jbyte *)d->pcm);
    if ((*env)->ExceptionCheck(env)) return JNI_FALSE;
    d->serial++;
    return JNI_TRUE;
}

JNIEXPORT void JNICALL Java_me_skywars2_media_client_Mp4Decoder_cancelNative(
        JNIEnv *env, jclass type, jlong handle) {
    (void)env; (void)type;
    Decoder *d = (Decoder *)(intptr_t)handle;
    if (d) atomic_store(&d->cancelled, 1);
}

JNIEXPORT void JNICALL Java_me_skywars2_media_client_Mp4Decoder_closeNative(
        JNIEnv *env, jclass type, jlong handle) {
    (void)env; (void)type;
    release((Decoder *)(intptr_t)handle);
}
