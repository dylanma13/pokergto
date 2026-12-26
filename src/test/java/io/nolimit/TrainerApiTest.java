package io.nolimit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.*;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {"nolimit.key-path=target/integration.key"})
@AutoConfigureMockMvc
class TrainerApiTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired ReplayCodec codec;

  private JsonNode send(String path, Object payload, int expected) throws Exception {
    var result =
        mvc.perform(
                post("/api/" + path)
                    .contentType("application/json")
                    .content(json.writeValueAsBytes(payload)))
            .andExpect(status().is(expected))
            .andExpect(header().doesNotExist("Set-Cookie"))
            .andReturn();
    return json.readTree(result.getResponse().getContentAsString());
  }

  private Settings settings() {
    return new Settings(
        "Drill", 6, "Random", 100, 100, "Mixed", "Flop", "Facing bet", "As Ts", "2s Jc Ks", 10);
  }

  private JsonNode start() throws Exception {
    return send("deal", Map.of("settings", settings()), 200);
  }

  private TrainerApi.Move move(JsonNode state, String action) {
    return new TrainerApi.Move(
        state.get("token").asText(),
        state.get("progress").asText(),
        state.at("/hand/id").asText(),
        state.at("/hand/step").asInt(),
        action,
        0);
  }

  @Test
  void directPlayWithNoAccounts() throws Exception {
    mvc.perform(get("/healthz")).andExpect(status().isOk()).andExpect(content().string("ok"));
    for (String old : List.of("session", "history", "login", "export"))
      mvc.perform(get("/api/" + old)).andExpect(status().is4xxClientError());
    var d = start();
    JsonNode h = d.get("hand");
    assertFalse(h.has("runout"));
    assertFalse(h.has("seed"));
    assertFalse(h.has("model"));
    for (int i = 0; i < 6; i++)
      assertEquals(i == h.get("hero").asInt() ? 2 : 0, h.get("seats").get(i).get("cards").size());
    assertEquals("Gutshot + flush draw", h.get("draw").asText());
    var res = send("act", move(d, "Call"), 200);
    assertTrue(res.at("/hand/done").asBoolean());
    assertTrue(res.hasNonNull("report"));
    assertEquals(1, res.at("/learning/moves").asInt());
    assertEquals(0, start().at("/learning/moves").asInt());
    var replay =
        send(
            "replay",
            Map.of("token", d.get("token"), "progress", res.get("progress"), "single", true),
            200);
    assertNotEquals(h.get("id"), replay.at("/hand/id"));
    assertEquals(h.get("seats"), replay.at("/hand/seats"));
    var second = send("act", move(replay, "Fold"), 200);
    assertTrue(second.at("/context/replay").asBoolean());
    assertEquals(1, second.at("/learning/moves").asInt());
    send("act", move(second, "Call"), 400);
  }

  @Test
  void preservesRotationAcrossPosts() throws Exception {
    Set<Integer> heroes = new HashSet<>();
    var state = start();
    for (int i = 0; i < 6; i++) {
      assertTrue(heroes.add(state.at("/hand/hero").asInt()));
      state = send("deal", Map.of("settings", settings(), "progress", state.get("progress")), 200);
    }
  }

  @Test
  void rejectInvalidStatesAndChoices() throws Exception {
    var d = start();
    send("act", move(d, "Check"), 400);
    send("act", Map.of("token", "missing"), 409);
    send("replay", Map.of("token", d.get("progress"), "progress", d.get("token")), 409);
    send("deal", Map.of("settings", Map.of("players", 10)), 400);
    send("deal", Map.of("settings", settings(), "progress", "old installation"), 200);
    send("validate", settings(), 200);
  }

  @Test
  void restartKeepsReplays(@TempDir Path dir) throws Exception {
    Path path = dir.resolve("server.key");
    var first = new ReplayCodec(json, path, "");
    var next = new ReplayCodec(json, path, "");
    var other = new ReplayCodec(json, dir.resolve("other.key"), "");
    String sealed = first.seal(settings());
    assertEquals(settings(), next.open(sealed, Settings.class));
    assertThrows(ReplayCodec.Expired.class, () -> other.open(sealed, Settings.class));
  }

  @Test
  void comparingAssumptionsDoesNotAdvanceTheHandOrTeachTheBots() throws Exception {
    var settings =
        new Settings(
            "Drill",
            2,
            "BB",
            100,
            100,
            "Mixed",
            "River",
            "Facing bet",
            "Ad Jc",
            "Ts 2s 8d As 6c",
            10);
    JsonNode start = send("deal", Map.of("settings", settings), 200);
    var move = move(start, "Call");
    var nit = send("compare", new TrainerApi.Comparison(move, "Nit"), 200);
    var loose = send("compare", new TrainerApi.Comparison(move, "Maniac"), 200);
    assertNotEquals(nit.at("/analysis/rangeEquity"), loose.at("/analysis/rangeEquity"));
    assertFalse(nit.has("progress"));
    send("compare", new TrainerApi.Comparison(move, "Unknown"), 400);
    var state = send("act", move, 200);
    var progress = codec.open(state.get("progress").asText(), TrainerApi.Progress.class);
    assertEquals(1, progress.model.observations);
    assertEquals(1, Arrays.stream(progress.reads.folds).mapToLong(x -> x.total).sum());
  }

  @Test
  void restrictedDrillDoesNotUpdateTheOpenGameModel() throws Exception {
    var settings =
        new Settings("Drill", 2, "BB", 6, 6, "GTO", "Preflop", "Shove or fold", "Kh Kd", "", 10);
    var state = send("deal", Map.of("settings", settings), 200);
    send("compare", new TrainerApi.Comparison(move(state, "Call"), "TAG"), 400);
    var after = send("act", move(state, "Call"), 200);
    var progress = codec.open(after.get("progress").asText(), TrainerApi.Progress.class);
    assertEquals(0, progress.model.observations);
    assertTrue(after.at("/report/accepted").asBoolean());
  }
}
