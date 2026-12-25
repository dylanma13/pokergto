package io.riverlab;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:h2:mem:integration;MODE=PostgreSQL",
      "spring.datasource.username=sa",
      "spring.datasource.password="
    })
@AutoConfigureMockMvc
class TrainerApiTest {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;

  private String token(MockHttpSession session) throws Exception {
    var response =
        mvc.perform(get("/api/session").session(session))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse();
    return json.readTree(response.getContentAsString()).get("csrf").asText();
  }

  private MockHttpSession player(String name) throws Exception {
    var session = new MockHttpSession();
    var csrf = token(session);
    mvc.perform(
            post("/api/register")
                .session(session)
                .header("X-CSRF-TOKEN", csrf)
                .contentType("application/json")
                .content(
                    json.writeValueAsBytes(Map.of("username", name, "password", "testing-only"))))
        .andExpect(status().isOk());
    mvc.perform(
            post("/api/login")
                .session(session)
                .header("X-CSRF-TOKEN", csrf)
                .param("username", name)
                .param("password", "testing-only"))
        .andExpect(status().isNoContent());
    return session;
  }

  @Test
  void privateHandsAndSingleUseDecisions() throws Exception {
    mvc.perform(get("/api/history")).andExpect(status().isUnauthorized());
    var first = player("player_one");
    var csrf = token(first);
    var config =
        new Settings(
            "Drill", 2, "BTN", 100, 100, "GTO", "Flop", "Facing bet", "Qs Js", "Ts 9s 8s", 10);
    mvc.perform(
            post("/api/deal")
                .session(first)
                .contentType("application/json")
                .content(json.writeValueAsBytes(config)))
        .andExpect(status().isForbidden());
    var response =
        mvc.perform(
                post("/api/deal")
                    .session(first)
                    .header("X-CSRF-TOKEN", csrf)
                    .contentType("application/json")
                    .content(json.writeValueAsBytes(config)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.seats[1].cards").isEmpty())
            .andExpect(jsonPath("$.runout").doesNotExist())
            .andExpect(jsonPath("$.seed").doesNotExist())
            .andExpect(jsonPath("$.strength").value("Straight flush"))
            .andReturn()
            .getResponse();
    var id = json.readTree(response.getContentAsString()).get("id").asText();
    var request = json.writeValueAsBytes(new TrainerApi.Move(id, 0, "Call", 0));
    mvc.perform(
            post("/api/act")
                .session(first)
                .header("X-CSRF-TOKEN", csrf)
                .contentType("application/json")
                .content(request))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hand.done").value(true));
    mvc.perform(
            post("/api/act")
                .session(first)
                .header("X-CSRF-TOKEN", csrf)
                .contentType("application/json")
                .content(request))
        .andExpect(status().isBadRequest());
    var history =
        mvc.perform(get("/api/history").session(first))
            .andExpect(jsonPath("$.summary.total").value(1))
            .andReturn();
    long key = json.readTree(history.getResponse().getContentAsString()).at("/rows/0/id").asLong();
    mvc.perform(get("/api/history/" + key).session(first)).andExpect(status().isOk());
    var other = player("player_two");
    mvc.perform(get("/api/history").session(other)).andExpect(jsonPath("$.rows").isEmpty());
    mvc.perform(get("/api/history/" + key).session(other)).andExpect(status().isBadRequest());
    mvc.perform(post("/api/replay/" + key).session(other).header("X-CSRF-TOKEN", token(other)))
        .andExpect(status().isBadRequest());
  }
}
