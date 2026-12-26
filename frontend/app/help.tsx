export function Help() {
  return (
    <div className="body help">
      <h3>Playing a hand</h3>
      <p>
        In a quick drill you make one move. A full hand starts with the blinds.
        Play your decisions in order until you fold or reach the end. Opening a
        new deal replaces the one on screen. Choose Coaching in Full hand setup
        to see grades after each move or at the end of the hand.
      </p>
      <p>
        Use <kbd>F</kbd> to fold, <kbd>C</kbd> to check or call, and{" "}
        <kbd>R</kbd> to bet or raise. Raises are your total for this street. A
        percentage adds that share of the pot after your call. The optional
        timer never folds for you. Use 1–4 to select a preset before betting.
      </p>
      <h3>How deals work</h3>
      <p>
        Random positions cycle through every seat in a shuffled order. In quick
        drills, random streets cover preflop through river every four deals.
        Most flops have two or three players left. Freeze a position in Setup or
        use Random spot to return to mixed drills.
      </p>
      <p>
        Balanced practice gives you more playable starting hands and draws.
        You’ll still see misses. Natural shuffle deals cards without filtering.
        Neither mode selects cards based on the result or your opponents’ hands.
      </p>
      <h3>Reading the table</h3>
      <p>
        BB means big blinds. The button (D) moves last after the flop. SB and BB
        post the blinds. UTG acts first preflop at larger tables. LJ, HJ and CO
        are later positions before the button.
      </p>
      <h3>Reading a draw</h3>
      <p>
        With 6–7–8–9, a 5 or 10 makes a straight. That’s an open-ender. With
        6–7–9–10, only an 8 works. That’s a gutshot. A double gutshot has two
        separate gaps, either of which completes a straight.
      </p>
      <p>
        The card count shows how many unseen cards complete a draw on the next
        street. A card that makes both a straight and a flush counts once.
        Improving your hand can still leave you behind. Backdoor draws need both
        the turn and the river, so they’re excluded.
      </p>
      <h3>Understanding a grade</h3>
      <p>
        EV is the estimated average return if you played the same spot many
        times. EV lost is how far your choice fell below the highest estimate.
        Several moves can qualify. Bet sizes have their own tolerance.
      </p>
      <p>
        Equity is your share if everyone checks to showdown. Pot odds show the
        share needed to cover a call if nobody bets again. Future bets and side
        pots can change that calculation.
      </p>
      <p>
        Folding has zero EV from this point. Money you put in earlier is already
        in the pot. Equity counts every possible showdown heads-up, and with
        three players after the flop. Betting advice uses a limited set of sizes
        and can be sensitive to the assumed ranges.
      </p>
      <h3>Revisiting a decision</h3>
      <p>
        Compare opponents shows how the same move would fare against a different
        style. Review schedules up to five missed decisions at a time. Close
        decisions stay out of the queue.
      </p>
      <h3>Shove or fold</h3>
      <p>
        This heads-up drill limits the button to folding or going all-in. The
        big blind can call or fold. The chart assumes equal stacks, no ante and
        no rake. Regular play allows other sizes and can give a different
        answer.
      </p>
      <h3>Following a solve</h3>
      <p>
        Open Action frequencies &amp; EV, then Solver details. Each bar shows
        how often the solver would fold, check or call, and bet or raise at that
        point in training. On a heads-up river, a smaller gap means the two
        players have less to gain by changing their strategies within the
        modeled game.
      </p>
      <h3>Reviewing imported hands</h3>
      <p>
        Use Import hands in Review for English PokerStars cash-game text. Choose
        Imported under Filters to find these decisions. Select a decision to see
        earlier actions or replay from that point. The trainer deals fresh
        unseen cards and assumes no rake.
      </p>
      <h3>Studying a range</h3>
      <p>
        A range is a group of possible hands. In the chart, pairs sit on the
        diagonal, suited hands above and offsuit below. Select a square to
        practice that hand.
      </p>
    </div>
  );
}
