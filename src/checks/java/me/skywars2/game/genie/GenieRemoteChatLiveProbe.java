package me.skywars2.game.genie;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import me.skywars2.game.genie.script.GenieScriptReply;
import me.skywars2.game.genie.script.ScriptJson;

/** Explicit maintenance probe: private gateway config, native exported reference, actual cloud receipt. */
public final class GenieRemoteChatLiveProbe {
    private GenieRemoteChatLiveProbe() {}
    public static void main(String[] args) throws Exception {
        var config = JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();
        var folder = Path.of(args[1]);
        var remote = new GenieRemoteChatTransport(config.get("url").getAsString(), config.get("token").getAsString(),
                config.get("certificateSha256").getAsString());
        remote.connect();
        String prompt = Files.readString(folder.resolve("prompt.txt"))
                .split("\nYour previous response has a technical item-constructor error:", 2)[0]
                .replace("LuckyWars script lamp witness: canonical lucky stack", "Give me a stack of lucky blocks");
        String knowledge = Files.readString(folder.resolve("knowledge.json"));
        String contract = Files.readString(folder.resolve("contract.json"));
        var observation = remote.run(prompt, knowledge, contract, Files.readAllBytes(folder.resolve("verify_genie_program.py")));
        var parsed = GenieScriptReply.read(observation.reply(), observation.executions(), ScriptJson.parse(contract));
        var result = new JsonObject();
        result.addProperty("validCloudReply", true);
        result.addProperty("knowledgeCharacters", knowledge.length());
        result.addProperty("cloudExecutions", observation.executions().size());
        result.addProperty("decision", parsed instanceof GenieScriptReply.Grant ? "grant" : "reject");
        if (parsed instanceof GenieScriptReply.Grant grant) {
            result.addProperty("count", grant.count());
            result.addProperty("lootTable", grant.lootTable());
        }
        Files.writeString(Path.of(args[2]), result.toString());
        System.out.println("LIVE_GATEWAY " + result);
    }
}
