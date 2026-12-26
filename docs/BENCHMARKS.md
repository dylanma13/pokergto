# Measuring NoLimit 7

How close is the river strategy to equilibrium? Do the opponents change how they play? Which numerical shortcuts matter? These experiments use the Java implementation in this repository. All players are simulated. No real hand histories, paid solver outputs or private browser records were used.

## River strategy

A best response is the most profitable way to play against a known, fixed strategy. For each player, measure how much they could gain by switching to their best response. Add the gains together to get **NashConv**. Lower is better. For example, 0.1% of a 10 BB pot is a combined gain of 0.01 BB over the range game. An individual holding can still have a much larger error.

The solver ran five update schedules in a [48-spot pilot](river-schedules.csv) at the standard 192 iterations. Each variant used the same ranges and the same betting tree within a spot. The original linear rule has no regret discount. The selected rule discounts old regrets and weights each strategy by the cube of its iteration and the player’s reach probability.

| Schedule | Mean gap as % of pot |
| --- | ---: |
| Linear | 0.2775% |
| Quadratic | 0.2150% |
| Discounted quadratic | 0.1435% |
| Faster regret decay | 0.5484% |
| Discounted cubic | **0.1288%** |

The following two runs used different seeds from the pilot and from each other. Each run balances the button and big blind, unopened pots and facing a bet, and equal stacks of 20, 50, 100 and 200 BB. Both schedules retained the best measured checkpoint. Each comparison matched the cards, action, position, stack, state count and iteration budget.

| Independent test | Linear mean | Cubic mean | Reduction in mean gap | Smaller gap with cubic |
| --- | ---: | ---: | ---: | ---: |
| [192 iterations](river-standard.csv) | 0.2730% | 0.1314% | 51.8% | 237 / 256 |
| [768 iterations](river-holdout.csv) | 0.0409% | 0.0164% | 60.0% | 487 / 512 |

Means are fractions of the current pot expressed as percentages. In deep analysis the largest observed gap fell from 0.1271% to 0.0640%. The mean improvement was 63.0% in unopened pots and 49.9% when facing a bet. The change in update schedule helped on average in each depth group. Individual spots can favor the simpler schedule.

The [checkpoint trace](river-audit-7.csv) illustrates why the solver keeps the best strategy so far. On K♠ 7♥ 8♣ A♦ 2♠ with 100 BB starting stacks, the gap was 0.00853 BB after 192 iterations. It rose to 0.01560 BB at 384, then fell to 0.00236 BB at 768.

Both methods used version 7’s enlarged size grid and limited raises. This isolates the update rule. It does not measure a win rate, guarantee an improvement on each hand, or compare all of version 6 with all of version 7. See the [previous release report](HISTORY.md) for earlier experiments.

## Exact all-in equity and the short-stack game

[PreflopGenerator](../src/test/java/io/nolimit/PreflopGenerator.java) evaluated 1,712,304 boards per matchup after grouping equivalent suit assignments and reversed seats. The [table](../src/main/resources/poker/heads-up.csv) has 47,008 data rows, covering **80,491,986,432 board comparisons**. [PreflopVerifier](../src/test/java/io/nolimit/PreflopVerifier.java) reversed seats, changed suit labels and checked every row with its own evaluator. All win and tie counts agreed.

The 980,636-byte table uses LF endings. Its SHA-256 is `1ea3d12473110d5c6b135951a6811724f4f56da50937e456ff4a5beb58880120`. A specific pair of aces has about 85.2% equity against a uniformly random heads-up holding.

The [shove-or-fold audit](push-fold.csv) solves both seats at all 14 supported equal-stack depths. The largest measured combined best-response gain was 0.00000468 BB per deal at 3 BB. All solutions reached the stopping criterion within 1,024 iterations.

| Stack | Button shove range | Big blind call range |
| --- | ---: | ---: |
| 4 BB | 73.8% | 74.0% |
| 10 BB | 58.3% | 37.4% |
| 20 BB | 40.1% | 21.7% |
| 30 BB | 32.8% | 14.8% |

Each range percentage averages the probabilities over the 1,326 starting combinations. Observing a shove changes the relative frequency of the blind’s cards through blockers. The solver accounts for that in EV and the gap. The chart percentages describe range width before conditioning on the other seat’s action. A full game with limps and smaller raises has different incentives.

## Evaluating actions and removing blocked cards

### Flop

The [flop check](flop-audit.csv) used 128 heads-up scenarios at 10, 30, 100 and 200 BB. Each trained for 96,000 traversals. Half used baseline self-play. The others used a Nit or Calling station. For each frozen strategy, the evaluator integrated all 2,140,380 ordered turn, river and opponent assignments, combining those with identical outcomes and decisions.

For comparison, a separate path sampled 262,144 deals per scenario and played out each available first action. Of 688 actions, 624 had nonzero sampling error. Of these, 600 landed within 1.96 reported standard errors of the integrated EV. The largest absolute difference was 2.37 standard errors. The largest discrepancy in fold probability was 0.244 percentage points. The action estimates share deals and are correlated.

This checks the grouping and integration against simulated play under the same policy. Both paths share game rules, range assumptions and strategy abstractions. A strategy can still be wrong even when its payoffs are measured precisely.

### Three players

Drawing cards for one opponent changes which hands remain for another. Without a correction, a first hand that blocks much of the next player’s range can be overrepresented. The [card-removal audit](removal-audit.csv) compared two estimates on identical samples against the exhaustive three-way calculation. Each of 512 river scenarios used 1,048,576 sampled opponent pairs. The concentrated test gave hands containing neither of two designated cards just 1.5% of their original weight in both ranges.

| Opponent ranges | Scenarios | Mean absolute error before correction | With correction |
| --- | ---: | ---: | ---: |
| Standard Nit and LAG scenarios | 256 | 0.0534 pp | 0.0187 pp |
| Concentrated on the same cards | 256 | 0.4011 pp | 0.0190 pp |

Errors are percentage points of equity. The test isolates the sampler at a high budget. Live three-way postflop showdown equity uses exhaustive counting. Remaining sampled decisions use smaller budgets and can have larger errors.

## Opponent behavior

### Does style matter?

In the [opening-shove check](bot-audit-7.csv), the button moves all in heads-up. The bot has no personal history. Give the big blind each possible starting combination in turn and average its modeled fold probability. The rates describe software behavior before conditioning on specific hero cards.

| Profile | Fold to 10 BB | Fold to 100 BB |
| --- | ---: | ---: |
| Nit | 89.1% | 99.0% |
| TAG | 78.7% | 98.6% |
| LAG | 67.3% | 97.9% |
| Calling station | 37.4% | 81.6% |
| Maniac | 46.7% | 92.8% |
| Recreational | 63.0% | 96.9% |

### Does experience change a decision?

The [full-hand trial](opponent-audit.csv) used six bot styles, two table sizes, three scripts and 250 hands per combination. It ran 9,000 hands with 25,192 scripted decisions, 38,902 bot actions and 3,691 showdowns. The scripts make extreme choices independent of card strength. One folds to 78% of bets, one folds to 7%, and one raises 64% of the time when allowed after surviving the fold decision. The last script sometimes shoves.

Every 50 hands, the audit asked each learned policy what it would do in the same heads-up spot. The button limps, the big blind holds 7♦ 3♥ and the equity input is fixed at 31%. These are **raise probabilities after 250 heads-up hands**, taken directly from the policy.

| Bot | Frequent folder | Frequent caller | Frequent raiser |
| --- | ---: | ---: | ---: |
| Nit | 4.0% | 0.7% | 0.4% |
| TAG | 18.3% | 3.3% | 2.4% |
| LAG | 52.2% | 8.7% | 7.7% |
| Calling station | 3.5% | 2.4% | 2.2% |
| Maniac | 93.4% | 45.0% | 28.6% |
| Recreational | 30.1% | 5.9% | 3.9% |

The second probe asks whether J♥ J♦ should call a 100 BB opening shove. The Nit went from less than 1% before training to about 99% after the frequent raiser. That script jams far more hands than a typical player. Each condition has a single seeded trajectory. These tests demonstrate adaptation and do not establish that the responses are profitable against humans.

### Can a bot predict folds?

The [forecast test](adaptation.csv) scored **10,240,000** decisions. Each of four scripted behaviors ran 10,000 independent restarts of 256 decisions. Forecasts were recorded before revealing the action. The score is the mean squared difference between the predicted probability of folding and the observed 0 or 1 outcome, called the Brier score. Lower is better.

| Script | Overall fold rate | Confidence-weighted PlayerModel | Adaptive blend |
| --- | ---: | ---: | ---: |
| Constant 40% fold probability | **0.24250** | 0.24619 | 0.24450 |
| Folds more to larger bets | 0.25351 | 0.22906 | **0.20597** |
| Reverses size preference halfway | 0.25381 | 0.25766 | **0.22057** |
| Changes size preference by street | 0.25226 | 0.25485 | **0.23111** |

The adaptive blend improved on the confidence-weighted model in all four tests. The global rate still won against a player with a constant fold probability. Tracking extra detail can add noise when the underlying behavior never changes. The unchanged `PlayerModel.java` supplies one of the forecasts. The new combination and decay logic lives in `TableReads.java`. The GTO bot stays separate.

## Runtime and checks

[One worker](solver-v7-1.csv) and [four workers](solver-v7-4.csv) ran the same fixtures in separate Java 21 processes on a Linux workspace with a four-CPU quota. Each used a 768 MB heap, three warmups and nine timed calls per fixture. Other experiment processes had finished. These medians exclude Spring, network latency and browser rendering.

| Fixture | One worker | Four workers | Speedup |
| --- | ---: | ---: | ---: |
| Uncached flop equity table | 106.2 ms | 50.8 ms | 2.09× |
| Heads-up flop grade | 470.6 ms | 253.7 ms | 1.86× |
| Heads-up river grade | 256.4 ms | 265.5 ms | 0.97× |
| 169-class preflop chart | 1,852.7 ms | 920.8 ms | 2.01× |

The river grade ran slightly slower with four workers in this test. The engine synchronizes frequently on this fixture. Timings depend on CPU scheduling and JIT compilation. The repeated results matched by equality within each process. The result checksums matched between processes on all four fixtures. Hashes can collide, so a separate test also compares complete reports from concurrent requests.

- A clean Java build ran 68 tests. The Playwright suite passed all 13 tests in Chromium, including local history isolation, duplicate imports, full-hand recaps, scheduled review and keyboard navigation.
- The [randomized run](soak-7.txt) played 4,096 drills and full hands across 2–9 seats, grading 5,274 decisions. It checked action legality against the live game, the frequency sum, EV bounds, finite outputs and chip balance at showdown. It included off-grid bets. Durations in this log overlap other experiments.
- A layout check tested nine seats at 12 widths from 320 to 1,600 CSS pixels. A separate axe-core 4.10.3 scan found no reported violations across 11 sampled interface states with WCAG 2.0 and 2.1 A and AA tags and best practices enabled. Automated checks cannot cover all interactions, assistive technology or device behavior.

## Run the experiments

From the folder containing `pom.xml` with JDK 21, use PowerShell. The Java programs write CSV or progress text to the console. A full run can take hours. Each line after the variable assignments runs independently.

```powershell
.\mvnw.cmd clean package
$cp = "target\classes;target\test-classes"
$args1 = @("-Xmx512m", "-Dnolimit.threads=1", "-cp", $cp)

java @args1 io.nolimit.RiverAudit 48 192 6211
java @args1 io.nolimit.RiverAudit 256 192 614829 LINEAR CUBIC
java @args1 io.nolimit.RiverAudit 512 768 841752 LINEAR CUBIC
java @args1 io.nolimit.SolverAudit gap
java @args1 io.nolimit.PushAudit
java @args1 io.nolimit.FlopAudit 128 262144 6784421
java @args1 io.nolimit.CardRemovalAudit 512 1048576 710822
java @args1 io.nolimit.SolverAudit bots
java @args1 io.nolimit.OpponentAudit 50 5
java @args1 io.nolimit.AdaptationAudit 10000 830971
java @args1 io.nolimit.Benchmark soak 4096

java -Xmx768m "-Dnolimit.threads=1" -cp $cp io.nolimit.SolverAudit 9
java -Xmx768m "-Dnolimit.threads=4" -cp $cp io.nolimit.SolverAudit 9
```

The table ships with the app. To audit the distributed data directly, run the verifier. To regenerate the data independently, use the generator with a fresh output directory. It reuses completed chunks when restarted. The final argument is the number of worker threads.

```powershell
java -Xmx512m -cp $cp io.nolimit.PreflopVerifier src\main\resources\poker\heads-up.csv 4
java -Xmx512m -cp $cp io.nolimit.PreflopGenerator target\preflop 4
Get-FileHash .\target\preflop\heads-up.csv -Algorithm SHA256
```

The [engine guide](ENGINE.md) covers the algorithms and limitations. The [README](../README.md) covers building the frontend and running the Playwright suite.
