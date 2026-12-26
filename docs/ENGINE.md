# How a decision is graded

A decision starts with a public betting history and the player’s two cards. NoLimit estimates the value of each legal action from that point. Previously invested chips stay in the pot. Folding returns zero additional big blinds. A positive call value means calling earns more on average than folding against the assumed range and continuation strategy.

## Where to start in the source

Java lives under `src/main/java/io/nolimit`. The browser code lives under `frontend/app`.

| Question | Read first |
| --- | --- |
| How are the cards and positions chosen? | `DealMixer`, `DrillDealer` and `Settings` |
| Who can act and what can they bet? | `Hand`, then its search representation `TreeState` |
| How do we get from the visible table to a range? | `Ranges` and `BoardEquity` |
| Which algorithm runs? | `StrategyEngine.solve` |
| How are the grade and explanation made? | `Coach.grade` and `Explanation` |
| How do bots decide? | `OpponentPolicy`, `BetSizing`, `TableReads` and `PlayerModel` |
| How do I trace an action through the stack? | `actions.tsx` → `page.tsx` → `library.ts` → `TrainerApi.act` |
| Where does history live? | `library.ts`, `review-schedule.ts` and `summarize.ts` |

The test directory contains runnable audit programs and a smaller one-street solver used in regression tests. The release JAR only contains the live engine.

## Dealing and betting

`DealMixer` draws without replacement from shuffled cycles. For each table size it tracks positions separately. Each random position occurs once per cycle, with no consecutive repeat at the boundary. Fixed positions leave that cycle untouched. Random drills also cycle through the four streets. Each ten random actions include four unopened situations, five ordinary facing-bet spots and one additional facing-bet spot that becomes a 3-bet preflop. Preflop blind payments can still require a call in an unopened pot.

Generated opening sizes range from 2 to 3 BB. Postflop bets sample 25%, one third, 50%, two thirds, 75% or 100% of the pot, with small and medium sizes more frequent. Prices are rounded to 0.1 BB and limited by the shortest live stack. Custom pot and bet settings override these rules. Postflop drills sample two, three or four live players with respective probabilities of 60%, 30% and 10%, capped by table size. Folded blinds contribute dead money. A custom pot, individual seat overrides or the all-players option keep every seat live. Drills construct one decision. They do not simulate every earlier action. Full hands follow actual betting from the blinds.

Balanced practice draws targets in separate ten-deal cycles per street. Flops and turns target two misses, three draws, three pair-strength hands and two stronger holdings. A draw can include a pair. The stronger band includes overpairs and high-kicker top pairs. The river uses three misses, four pair-strength hands and three stronger holdings. Preflop and full hands use the same 2/3/3/2 proportions across starting equity ranges separated at 46%, 52.5% and 60% against a random heads-up opponent. The benchmark labels those tiers MISS, DRAW, PAIR and VALUE for consistency. They describe relative starting strength preflop.

For each target the mixer samples up to 250 candidate visible deals before falling back to an unfiltered draw. It samples the remaining deck after choosing the visible cards. Full-hand boards are always unfiltered. Natural shuffle, fixed hole cards and fixed boards skip target selection. Outcomes and solver recommendations play no role in selection. Balanced practice changes the distribution of starting situations, so results should not be interpreted as real-table win rates.

`DrillDealer` reaches the requested decision by playing the current street through the same legal action checks as a full hand. This includes intervening folds, limps, raises, and checks before a bet. Postflop drills start from synthetic contributions on previous streets. When a requested situation needs the first actor to face a raise, the drill gives them a legal earlier action. Read the hand log for that sequence.

Each seat tracks chips remaining, total contribution, street contribution, and the price at which it last acted. Amounts use integer tenths of a big blind. A raise specifies the street total. A short all-in can increase the price without reopening action. The simulator assigns odd chips clockwise from the left of the button. The solver uses fractional shares for ties.

## Information available to the solver

A card is a rank times four plus a suit. `Cards.score` compares the best five cards. `HandReading` distinguishes open-enders, gutshots, double gutshots and overlapping flush draws. The draw count describes cards that complete the draw on the next street. Some of those cards can improve an opponent too.

`Ranges` computes weights for every legal two-card combination. Position, publicly visible actions, bet size and the board available **at the time of each action** change the weights. Unseen opponents and the actual future runout are excluded from grading. The distribution remains an assumption about how people play. A profile review changes those assumptions. The independent baseline ignores the browser’s personal tendency model.

For heads-up self-play, the engine rejects overlapping independent hands. With a fixed hero hand it excludes those cards directly. In a multiway game it draws opponents in shuffled order, conditioning each draw on the cards already used. Sequential draws alone would favor hands that block many combinations for the next player.

The correction in `Ranges.Distribution.remainingRatio` uses the weight still available after blockers. It subtracts each blocked card’s marginal mass and restores pairs subtracted twice. Each deal receives the product of the remaining fractions divided by the corresponding uniform-deck fractions. The uniform factors are constant for a given number of players and help keep the scale stable. `GameSearch` uses these weights in training and evaluation. `ActionValues` computes a self-normalized weighted mean and the paired sampling error of differences between sizes. Finite samples still have error, particularly with concentrated ranges.

## Choosing the calculation

| Situation | Strategy calculation | Showdown calculation |
| --- | --- | --- |
| Equal-stack shove-or-fold drill | Two-action CFR+ over all 169 classes | Exact class matchups with blockers |
| Closing heads-up all-in | Compare call with fold | All compatible pairs and boards |
| Closing three-way all-in after the flop | Compare call with fold and settle each side pot | Exhaustive weighted showdown |
| Heads-up baseline river | Discounted CFR+ with both ranges and a finite size grid | All legal holdings |
| Heads-up turn, deep heads-up flop, profile river | Sampled training or fixed rival profile, then exhaustive evaluation of the frozen strategy | All legal deals |
| Other regular games | Sampled training and action evaluation | Exhaustive heads-up on every street and three-way after the flop. Sampling for larger fields and three-way preflop |

A closing call must leave no further betting action. Side pots can give a call a different value than a single equity percentage times the total pot.

### Exact preflop data

Four distinct cards leave 48 unseen cards and 1,712,304 possible final boards. `MatchupKey` finds a canonical representation over the 24 suit relabelings and seat swaps. Its sign identifies the first hand in the stored result. This preserves whether two hands share a suit. The generator computes 47,008 distinct matchups and saves wins and ties in [heads-up.csv](../src/main/resources/poker/heads-up.csv). A separate verifier uses a different scorer and checks the seats in reverse.

The table includes all data needed at launch. `PreflopEquity` counts ties as half a win. Against a random opponent, a specific hand faces 1,225 legal pairs and 2,097,572,400 pair-board assignments. Suit-specific ranges use individual matchup records. Suit-symmetric games can group all 169 starting classes using exact compatibility counts. `PreflopTerminal` integrates the opponent’s fold probability and the value when called for a closing heads-up shove. This removes runout noise for that action. The opponent’s folding strategy can still be approximate.

### Three players and side pots

With three players and a flop, fixing the hero’s two cards leaves 1,081 unordered board completions. For each board there are 990 first-opponent holdings, then 903 second-opponent holdings after removing the first pair. A naïve loop evaluates almost a billion assignments.

`ThreeWay` classifies each hand as ahead of, tied with or behind the hero. It keeps second-opponent mass totals for each outcome and each card. Removing the first hand’s two cards then costs a few subtractions. The nine joint results are sufficient to settle every pot the hero can win. Both opponents’ cards and their separate weights are respected. `MultiwayTest` checks this against a direct double loop on the river.

### Shove or fold

This is a separate, heads-up, no-ante, no-rake game. Both players start with `D` big blinds and post 0.5 and 1. The button can fold or shove. The big blind can fold or call. With button equity `q`, the incremental payoffs in BB are

| Action | Value over folding at the decision |
| --- | ---: |
| Shove and take the blinds | 1.5 |
| Shove and get called | `2Dq − (D − 0.5)` |
| Call from the big blind | `2D(1 − q) − (D − 1)` |

`PushFold` alternates regret-matching-plus updates over all 169 classes per player. A class receives the exact conditional weight of each compatible opposing class. The blind’s counterfactual regret includes how often the button shoves. The displayed call EV conditions on having faced the shove. Each seat has a single decision, so average policy uses iteration-squared weighting with no prior own-action reach term.

The solver measures the combined unilateral best-response gain in BB over the starting deal. It checks powers of two from 16 through 4,096 iterations, keeps the smallest measured gap and can stop below 0.000005 BB. Solutions are cached only for supported depths. Regular heads-up play allows limps and smaller raises, so the restricted chart has a different game tree.

### River search

`RiverCfr` enumerates both players’ ranges. It sums compatible mass and wins using sorted showdown ranks and card-removal counts. At each decision the acting player observes their own hand and public actions. The root considers the legal sizes built by `TreeState` and the submitted off-grid size if needed. After a check the other player can use the opening grid. Where allowed, a raise can have a regular and a larger size. The continuation tree limits further raises.

Training alternates players for 192 iterations, or 768 in deep mode. At iteration `t`, previous nonnegative regrets are multiplied by `(t−1)^1.5 / (1 + (t−1)^1.5)` before adding new regret and clipping below zero. Average policy uses own reach times `t³`. At checkpoints, each player is allowed to take their best response to the other’s fixed strategy. The solver retains the lowest measured sum of these gains, called NashConv. The figure concerns the entire range game on that particular betting tree. It is different from one hand’s EV loss.

### Earlier streets and multiway decisions

`GameSearch` uses external sampling. It samples private cards and the runout, explores the traversing player’s legal actions and samples the other players’ moves. Opponent-style analysis locks rivals to the corresponding response policy. Standard training uses 24,000 traversals. Deep training uses 96,000. Four deterministic streams exchange root regrets at eight barriers. Continuation strategies merge by accumulated mass. `SolverPool` limits concurrent workers across requests and uses fixed partitions for deterministic reductions. `NOLIMIT_THREADS` accepts 1–8 and defaults to at most four workers.

The search groups nearby strengths, prices, leverage, position and legal-action states. Its memory of earlier actions and the choice of future bet sizes are limited. For sampled evaluation, the solver compares sizes on 4,096 standard or 16,000 deep deals. It reuses the same cards and action random stream for paired comparisons. A local regret update refines the action mix for the actual hand. It removes clearly inferior exploration choices when the EV difference exceeds both the grading margin and 2.58 paired standard errors.

A deep heads-up flop enumerates all 2,140,380 ordered turn, river and rival assignments. The turn strength lookup only sees the turn. The two orders of a final board can share a river ranking. Equivalent assignments are grouped by the strength bins and winner that the frozen policy uses. The engine sums the probability of each group and integrates every continuation action. On a heads-up turn this covers 45,540 assignments. After exhaustive evaluation the hand-specific mix retains actions inside the grading margin.

Training drift describes a change in the average root mix between midpoint and finish. The final checkpoint shown for sampled games includes the hand-specific evaluation. Drift is a diagnostic. Only the restricted and river range games above have a computed best-response gap.

## Grading and studying a hand

`Coach` compares the EV of the submitted action with the highest modeled EV from the current decision. An action within 0.5% of the contestable pot or 0.025 BB, whichever is larger, qualifies. An action with at least 4% frequency has a wider margin informed by the paired sampling error. A submitted size can also match an accepted size within the configured percentage. Excess chips that nobody can call are excluded from the comparison. The raw EV difference remains visible even when a nearby size qualifies.

`Explanation` uses the actual call cost, equity, pot, draws and alternative actions. A sample too noisy to clearly separate two moves is flagged for review. Sampling errors describe evaluation noise only. They omit uncertainty about the ranges, abstraction and amount of training.

**Compare opponents** regrades the same move with all rivals set to one style, using the standard analysis budget. **Exact hand** compares two specific hands against the board visible at that point. It counts wins, ties and losses. On the flop it groups the 990 possible final boards by next card, counting each completion in both orders. The 45 turn equities average back to the overall result. On the turn there are 44 possible rivers. Neither study operation changes the stored grade or trains opponents.

## Opponents and personal learning

`PlayerModel.java` is the existing online three-class logistic model. Its features use public information. The model predicts fold, passive play or aggression, masks illegal options, scores the prediction, then updates its weights. The baseline GTO bot uses a smaller independent search. The other six profiles vary entry thresholds, tolerance for risk, bluff frequency, value aggression and sizing.

`TableReads` tracks responses by street and required call equity, with separate all-in observations. Long and short histories retain 94% and 74% of their prior mass per comparable observation. The bot compares an overall fold rate, a confidence-weighted model prediction and two estimates from recent similar decisions. Each forecast is scored against the next real decision with squared probability error. Older errors are discounted by 0.975 per observation. Better-performing forecasts receive more weight. Existing histories with no calibration data initially retain the old prediction.

`BetSizing` evaluates candidate prices heads-up against the human after enough observations. It accounts for fold probability, the possibility of a raise and how a stronger continuing range changes the expected payoff. The recreational style keeps more sizing variation. Frequent large bets can also widen the range bots assign to the human. These are modeling choices. Their measured behavior is in the [benchmark report](BENCHMARKS.md).

## Hand history workflow

The client splits English PokerStars text into hands. For each new ID the server uses HandImporter to map active seats clockwise from the button, convert currency via BigDecimal, and step through Hand.act and Hand.advance with automatic opponents disabled. Invalid action order, inconsistent boards, unsupported blinds and malformed hands are rejected. A decision snapshot is sealed just before each action by the dealt player. Each revealed street gets freshly sampled hidden cards. The parser ignores showdown holdings and collection amounts. A completed hand is graded only after parsing succeeds. Cash-game grades use a zero-rake chip EV model.

The browser writes every decision and snapshot for a hand in a single IndexedDB transaction. It checks the hand ID index before analysis and again inside the transaction to handle duplicate tabs. The import endpoint takes no learner or current-hand token. Imported hands use the import date in local reports. The original stacks appear in replay and the nearest available preset is used for a fresh drill. Raw hand text passes through the server in memory, so use the local server for private files.

## Saved decisions and privacy

The browser stores visible results, notes and setup names locally. Setup validation sends only the configuration. Browser-side history search filters before pagination and a hand ID index supplies the timeline. Notes stay out of the API. CSV export includes notes and quotes spreadsheet formulas as text.

The Java server keeps a single installation key. `ReplayCodec` uses Java's AES-GCM implementation, a new random 96-bit nonce per snapshot, a 128-bit tag and distinct associated data for hand and progress records. Hand records contain hidden cards and the future board. Progress carries the opponent learner and rotation. The browser receives only the public view and opaque records. Reanalysis sends the original hand record and submitted move and leaves the stored grade, active hand and model unchanged. The app needs the original installation key for playback and continued learning. A changed key allows a new deal with fresh learning. There is no automatic transfer of v3 accounts into a shared browser.

A saved or missed set replays up to five of the matching rows as single decisions. Replaying a single history item can also resume its full hand. Each replay receives a new hand ID and leaves the source decision available. The replay exclusion for adaptive learning also applies to the sets.

Scheduled reviews attach to the original decision. A retry and its scheduling update share one browser transaction. An uncertain grade leaves the schedule unchanged. Regular game history remains separate from the opponent training signal. Personal learning excludes replays, imports and the restricted shove-or-fold game.
