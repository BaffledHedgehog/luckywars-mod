package me.skywars2.game.genie;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import me.skywars2.game.genie.script.ScriptJson;

/** Exercises the production attachment encoder without an account or a browser. */
public final class GenieRemoteChatTransportChecks {
    private GenieRemoteChatTransportChecks() {}

    public static void verify(String knowledge, String contract, byte[] verifier) {
        String prompt = "Wish with quotes: \"stone\"\nUnicode: \u043a\u0430\u043c\u0435\u043d\u044c";
        var result = JsonParser.parseString(GenieRemoteChatTransport.requestBody(prompt, knowledge, contract, verifier)).getAsJsonObject();
        require(result.size() == 4 && result.get("prompt").getAsString().equals(prompt), "exact request and fields");
        require(result.get("knowledge").getAsString().equals(knowledge), "complete reference index survives transport");
        require(result.get("contract").getAsString().equals(contract), "unchanged verifier contract");
        require(java.util.Arrays.equals(Base64.getDecoder().decode(result.get("verifier").getAsString()), verifier), "unchanged verifier bytes");
    }

    public static void main(String[] args) {
        var index = new JsonObject();
        index.addProperty("catalog", "x".repeat(1_100_000));
        String knowledge = index.toString();
        byte[] verifier = "print('verification')\n".getBytes(StandardCharsets.UTF_8);
        verify(knowledge, "{}", verifier);
        boolean oldRejected = false;
        var envelope = new JsonObject();
        envelope.addProperty("knowledge", knowledge);
        try { ScriptJson.canonical(envelope); }
        catch (IllegalArgumentException expected) { oldRejected = true; }
        require(oldRejected, "fixture reproduces the former pre-HTTP VM-budget failure");
        System.out.println("PASS: full index above VM text budget, exact Unicode/prompt/contract/verifier roundtrip; VM bounds unchanged");
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
