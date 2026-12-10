package br.com.celpebras.app;

import static org.junit.Assert.*;

import br.com.celpebras.app.live.LiveEvent;
import br.com.celpebras.app.live.LiveProtocol;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Base64;
import java.util.List;
import org.junit.Test;

public class LiveProtocolTest {
    @Test public void setupSemHandleMantemConfig() {
        JsonObject setup = JsonParser.parseString("{\"model\":\"models/x\",\"sessionResumption\":{}}").getAsJsonObject();
        JsonObject out = JsonParser.parseString(LiveProtocol.setupMessage(setup, null)).getAsJsonObject();
        assertEquals("models/x", out.getAsJsonObject("setup").get("model").getAsString());
        assertFalse(out.getAsJsonObject("setup").getAsJsonObject("sessionResumption").has("handle"));
    }

    @Test public void setupComHandleNaoAlteraOriginal() {
        JsonObject setup = JsonParser.parseString("{\"model\":\"m\"}").getAsJsonObject();
        JsonObject out = JsonParser.parseString(LiveProtocol.setupMessage(setup, "h123")).getAsJsonObject();
        assertEquals("h123", out.getAsJsonObject("setup").getAsJsonObject("sessionResumption").get("handle").getAsString());
        assertFalse(setup.has("sessionResumption"));
    }

    @Test public void mensagensDeEntrada() {
        JsonObject a = JsonParser.parseString(LiveProtocol.audioMessage(new byte[]{1, 2, 3, 4}, 2)).getAsJsonObject()
                .getAsJsonObject("realtimeInput").getAsJsonObject("audio");
        assertEquals("audio/pcm;rate=16000", a.get("mimeType").getAsString());
        assertEquals(Base64.getEncoder().encodeToString(new byte[]{1, 2}), a.get("data").getAsString());
        assertEquals("oi", JsonParser.parseString(LiveProtocol.textMessage("oi")).getAsJsonObject()
                .getAsJsonObject("realtimeInput").get("text").getAsString());
        assertTrue(LiveProtocol.audioStreamEndMessage().contains("audioStreamEnd"));
    }

    @Test public void parseChamadaDeFuncaoEResposta() {
        List<LiveEvent> e = LiveProtocol.parse(
                "{\"toolCall\":{\"functionCalls\":[{\"id\":\"c1\",\"name\":\"proxima_pergunta\",\"args\":{}}]}}");
        assertEquals(1, e.size());
        assertEquals(LiveEvent.Type.TOOL_CALL, e.get(0).type);
        assertEquals("c1", e.get(0).text);
        assertEquals("proxima_pergunta", e.get(0).name);

        JsonObject resp = new JsonObject();
        resp.addProperty("fim", true);
        JsonObject out = JsonParser.parseString(LiveProtocol.toolResponseMessage("c1", "proxima_pergunta", resp))
                .getAsJsonObject().getAsJsonObject("toolResponse").getAsJsonArray("functionResponses")
                .get(0).getAsJsonObject();
        assertEquals("c1", out.get("id").getAsString());
        assertTrue(out.getAsJsonObject("response").get("fim").getAsBoolean());
    }

    @Test public void parseSetupComplete() {
        List<LiveEvent> e = LiveProtocol.parse("{\"setupComplete\":{}}");
        assertEquals(1, e.size());
        assertEquals(LiveEvent.Type.SETUP_COMPLETE, e.get(0).type);
    }

    @Test public void parseConteudoDoServidor() {
        String audio = Base64.getEncoder().encodeToString(new byte[]{9, 8});
        String json = "{\"serverContent\":{\"inputTranscription\":{\"text\":\"oi\"},"
                + "\"modelTurn\":{\"parts\":[{\"inlineData\":{\"mimeType\":\"audio/pcm\",\"data\":\"" + audio + "\"}}]},"
                + "\"outputTranscription\":{\"text\":\"Olá\"},\"turnComplete\":true}}";
        List<LiveEvent> e = LiveProtocol.parse(json);
        assertEquals(4, e.size());
        assertEquals(LiveEvent.Type.INPUT_TEXT, e.get(0).type);
        assertArrayEquals(new byte[]{9, 8}, e.get(1).audio);
        assertEquals("Olá", e.get(2).text);
        assertEquals(LiveEvent.Type.TURN_COMPLETE, e.get(3).type);
    }

    @Test public void parseInterrupcaoRetomadaEGoAway() {
        assertEquals(LiveEvent.Type.INTERRUPTED, LiveProtocol.parse("{\"serverContent\":{\"interrupted\":true}}").get(0).type);
        List<LiveEvent> r = LiveProtocol.parse("{\"sessionResumptionUpdate\":{\"newHandle\":\"abc\",\"resumable\":true}}");
        assertEquals("abc", r.get(0).text);
        assertTrue(LiveProtocol.parse("{\"sessionResumptionUpdate\":{\"newHandle\":\"\",\"resumable\":false}}").isEmpty());
        assertEquals(LiveEvent.Type.GO_AWAY, LiveProtocol.parse("{\"goAway\":{\"timeLeft\":\"50s\"}}").get(0).type);
    }

    @Test public void parseErroEIgnoraDesconhecido() {
        assertEquals(LiveEvent.Type.ERROR, LiveProtocol.parse("{\"error\":{\"message\":\"x\"}}").get(0).type);
        assertTrue(LiveProtocol.parse("{\"usageMetadata\":{}}").isEmpty());
        assertTrue(LiveProtocol.parse("[1,2]").isEmpty());
    }
}
