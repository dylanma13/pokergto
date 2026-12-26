package io.nolimit;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class ImportTest {
  @TempDir Path temp;
  ReplayCodec codec;
  String source;

  @BeforeEach
  void before() throws Exception {
    codec = new ReplayCodec(new ObjectMapper(), temp.resolve("key"), "");
    source =
        Files.readString(Path.of("src/main/resources/static/NoLimit-example.txt"))
            .split("\\n\\s*\\n")[0];
  }

  HandImporter.Parsed parse(String s) {
    return new HandImporter(codec, 23).parse(s);
  }

  @Test
  void reconstructsPublicStateAndKeepsFutureCardsOut() throws Exception {
    var result = parse(source);
    assertTrue(result.showdown());
    assertEquals(4, result.decisions().size());
    var alternative =
        parse(source.replace("9h", "9d").replace("2c", "2s").replace("Jc Qh", "Ac Qh"));
    for (int i = 0; i < 4; i++) {
      Hand h = codec.open(result.decisions().get(i).token(), Hand.class);
      assertEquals(h.hero, h.turn);
      assertEquals(i, h.round);
      assertEquals(985, h.seats[h.hero].initial);
      assertEquals(0, h.hero);
      assertEquals(
          52 - 6 - 5,
          Cards.remaining(h.runout, h.seats[0].cards, h.seats[1].cards, h.seats[2].cards).length);
      if (i < 2) {
        Hand changed = codec.open(alternative.decisions().get(i).token(), Hand.class);
        assertArrayEquals(h.runout, changed.runout);
        assertArrayEquals(h.seats[2].cards, changed.seats[2].cards);
        assertEquals(h.log, changed.log);
      }
    }
    var river = codec.open(result.decisions().getLast().token(), Hand.class);
    assertEquals(155, river.pot());
    assertEquals(50, river.owed(river.seats[0]));
    assertEquals(List.of("Qd", "7s", "4c", "9h", "2c"), Cards.names(river.board()));
    assertFalse(new ObjectMapper().writeValueAsString(river).contains("Example Player"));
  }

  @Test
  void rejectsUnsupportedAndBrokenHandsBeforeGrading() {
    for (String invalid :
        List.of(
            source.replace("9h", "As"),
            source.replace("Big Blind: checks", "Small Blind: checks"),
            source.replace("No Limit", "Pot Limit"),
            source.replace("calls $5", "calls $7"),
            source.replace("posts small blind", "posts the ante"),
            source.replace("Dealt to", "Unknown"),
            source.replace("SUMMARY", "END"),
            source.replace("raises $2", "raises $6"))) {
      assertThrows(IllegalArgumentException.class, () -> parse(invalid));
    }
  }

  @Test
  void gradesAndReplaysWithoutTraining() {
    var api = new TrainerApi(codec);
    var result = api.importHand(new TrainerApi.Source(source));
    assertEquals(98.5, result.depth());
    var first = result.decisions().getFirst();
    assertEquals(0, first.hand().seats().get(2).cards().size());
    assertEquals("Raise", first.action());
    assertEquals(30, first.total());
    assertTrue(first.context().showdown());
    String progress = codec.seal(new TrainerApi.Progress());
    var replay = api.replay(new TrainerApi.Replay(first.token(), progress, true));
    var state =
        api.act(
            new TrainerApi.Move(
                replay.token(),
                replay.progress(),
                replay.hand().id(),
                replay.hand().step(),
                first.action(),
                first.total()));
    assertEquals(0, state.learning().moves());
    assertTrue(state.context().replay());
  }
}
