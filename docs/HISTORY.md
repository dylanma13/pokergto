# Measuring NoLimit 6

## Thread scaling

[One thread](solver-1.csv) and [four threads](solver-4.csv) ran identical fixed-seed workloads in separate Java 21 JVMs on the same Linux workspace with a four-CPU quota and a 512 MB Java heap. Each fixture ran three unmeasured warmups followed by nine timed calls. Times are medians. Every timed call matched the initial result within its JVM. The recorded checksums matched across thread counts for every fixture.

| Work | 1 thread | 4 threads | Speedup |
| --- | ---: | ---: | ---: |
| Uncached complete flop equity table | 80.8 ms | 41.3 ms | 1.96× |
| Heads-up flop review | 259.3 ms | 160.9 ms | 1.61× |
| Heads-up river review | 126.0 ms | 121.4 ms | 1.04× |
| 169-class preflop chart | 1,377.8 ms | 660.8 ms | 2.09× |

The grade tests include search and evaluation against warm board lookups. Each chart is computed from scratch. Timings exclude Spring, the network and browser rendering. The comparison uses the same version 6 code and training budget for both runs. River branches synchronize frequently and the river fixture showed little benefit. These small measurements depend on CPU scheduling, JIT compilation and other activity. A checksum is a useful regression signal with possible collisions. The suite also compares full concurrent reports.

## Strategy refinement

The [reference river](river-audit.csv) starts with 100 BB stacks and the big blind facing a bet with K♥ 9♥ on K♠ 7♥ 8♣ A♦ 2♠. The test measures the total improvement available to two best responses across both ranges. It fell from 0.12259 BB after 48 iterations to 0.01874 BB at the standard 192 and 0.00252 BB at 768. A checkpoint can also worsen. The displayed river strategy uses the smallest measured gap. This result applies to the modeled ranges and available sizes. It cannot establish optimality for unrestricted hold’em.

## Style audit

The [opening-shove experiment](bot-audit.csv) compares the six adaptive profiles before learning. The button moves all-in heads-up, both stacks are equal, and the big blind holds each of the 1,326 possible combinations in turn. The human hand is unknown. The harness averages the policy’s conditional fold probabilities with equal weight over holdings. It samples 1,200 compatible deals per holding to estimate equity against the modeled shove range. These are software behavior checks and make no claims about actual players.

| Big blind profile | Fold vs 10 BB | Fold vs 100 BB |
| --- | ---: | ---: |
| Nit | 88.9% | 98.9% |
| TAG | 78.3% | 98.5% |
| LAG | 66.9% | 97.8% |
| Calling station | 37.5% | 81.0% |
| Maniac | 46.4% | 92.5% |
| Recreational | 62.5% | 96.8% |

The tests also check that a nit calls aces, a player who keeps folding induces additional bluffs, and increased aggression widens the range assigned to future bets. The GTO bot is independent of player learning.

A separate randomized run with seed 9157 checked 127 decisions over 100 hands and drills. It verified betting legality, finite values, probability sums, risk bounds and chip conservation at showdown.

## Reproduce from PowerShell

Run from the folder containing pom.xml with JDK 21.

~~~powershell
.\mvnw.cmd test-compile
$classes = "target\classes;target\test-classes"
java -Xmx512m "-Dnolimit.threads=1" -cp "$classes" io.nolimit.SolverAudit 9
java -Xmx512m "-Dnolimit.threads=4" -cp "$classes" io.nolimit.SolverAudit 9
java -Xmx512m -cp "$classes" io.nolimit.SolverAudit gap
java -Xmx512m -cp "$classes" io.nolimit.SolverAudit bots
java -Xmx512m -cp "$classes" io.nolimit.Benchmark soak 100
~~~

# Earlier releases

The following historical measurements cover earlier versions. Current search budgets and measured timings appear above.

[Raw data](benchmark.csv) contains the results of a Java 21 run on Linux. These are small reproducible experiments that test different properties. The latency columns include construction and evaluation, depend on hardware, cache state, JIT compilation and concurrent workloads, and exclude network requests. The same seed and public state should give reproducible strategies.

## Heads-up equity audit

[24 test hands](equity-audit.csv) compare the old 128-sample strength lookup and the new rank sweep against a separate brute-force loop. Twelve flop and twelve turn cases cover 13,388,760 combinations of opponent holdings and future boards. Six hands are fixed examples. The other eighteen use seed 5071. The independent loop chooses the opponent first and uses the same underlying Java card evaluator, so this checks enumeration, blocker exclusion and tie accounting. PokerTest separately checks the card evaluator.

| Lookup | Mean absolute error | Worst absolute error |
| --- | ---: | ---: |
| Previous 128-sample estimate | 2.9201 percentage points | 6.4113 percentage points |
| Version 5 rank sweep | < 0.000001 percentage points | < 0.000001 percentage points |

These figures measure uniform heads-up showdown equity on this test set. They do not measure the quality of betting strategy or validate the assumed opponent ranges. The CSV preserves the input hands. Equity values are fractions and the two error columns use percentage points.

## Best-response test

Two players start the river with 100 BB initial stacks. The big blind holds 9♥ K♥ on K♠ 7♥ 8♣ A♦ 2♠. The code trains both ranges and enumerates two best responses against the averaged strategies. NashConv adds each player's possible gain from switching to their best response, in BB per deal, averaged over legal hand pairs. Lower values indicate a smaller remaining incentive to deviate inside the specified river tree.

| CFR+ iterations | Unopened | Facing half pot |
| ---: | ---: | ---: |
| 1 | 11.07618 | 21.11160 |
| 8 | 1.51874 | 1.27670 |
| 32 | 0.15481 | 0.16705 |
| 128 | 0.03149 | 0.02738 |
| 256 | 0.01169 | 0.01070 |
| 1,024 | 0.00144 | 0.00141 |

In a heads-up hand the big blind acts first postflop. The first column represents that unopened pot. The facing-bet case is a constructed decision. The improvement is specific to these trees, priors and action sizes. Individual holdings can have larger errors. River value in the CSV is the hero range's expected return from this point, counting prior contributions as sunk.

## Stability across seeds

The sampled engine tests A♠ K♥ with five seeds per budget and scenario. Each cell shows the sample standard deviation of the mixed strategy's estimated value in BB. The last column gives median elapsed time at the default budget.

| Spot | 2,000 traversals | 12,000 | 64,000 | Default ms |
| --- | ---: | ---: | ---: | ---: |
| Six players, UTG preflop | 0.60 | 0.82 | 0.43 | 424 |
| Two players, flop | 1.11 | 1.09 | 0.21 | 99 |
| Three players, turn | 0.45 | 0.17 | 0.05 | 113 |
| Nine players, river | 1.69 | 1.32 | 1.79 | 163 |

Deep analysis also increases the evaluation sample count from 4,096 to 16,000. For the flop hand, even the deepest solve switched between two raise sizes across seeds. Nine-handed river variance increased in this run. Five seeds are a diagnostic sample and give no guarantee about accuracy. The CSV's root_tv measures change in the underlying self-play policy between the half and full budgets. Policy stability alone cannot establish equilibrium. The sampled value conditions on the actual hand. The dominant move column encodes fold as -1, check or call as 0, and a raise or bet as the street total in tenths of a BB.

## Reproduce in PowerShell

Run from the folder containing pom.xml. Use a semicolon between the two classpath entries on Windows. On Linux use a colon.

```powershell
.\mvnw.cmd clean package
$cp = "target/classes;target/test-classes"
java -Xmx384m -cp $cp io.nolimit.Benchmark | Set-Content -Encoding ascii benchmark-local.csv
java -Xmx384m -cp $cp io.nolimit.EquityAudit | Set-Content -Encoding ascii equity-local.csv
java -Xmx384m -cp $cp io.nolimit.Benchmark soak 100
```

The version 5 randomized check completed 100 hands and drills, grading 144 decisions. It checks agreement on legal actions, normalized frequencies, finite EV estimates, nonnegative losses, bounds on risk, and chip conservation at showdown. The fixed seed is 9157. Change it in Benchmark.java to explore other cases.

AdvancedTest also checks weighted river equity against a separate 990-combination enumeration, including ties, and compares two identical public states after replacing secret cards with invalid values. A solver that consulted those cards would fail the test. The suites include side-pot layers, legal masks and online learning. These experiments do not validate strategic accuracy against commercial poker software.

## Historical practice mix in v4

This comparison records the version 4 release. Solver changes in version 5 can produce different action counts.

[Raw observations](mix-benchmark.csv) cover 180 decisions per configuration. All tables have six seats, 100 BB stacks and mixed styles. The test uses the same sequence of 180 seeds for each configuration and no learned tendencies. “Fold first” means the coach ranked folding highest by estimated value. No user moves are recorded. Check and call are the probe actions, so the solver sees the standard sizing grid.

| Configuration | Fold first | Check | Call | Bet | Raise |
| --- | ---: | ---: | ---: | ---: | ---: |
| Previous default, button facing a bet on a six-way flop | 153 (85.0%) | 0 | 8 | 0 | 19 |
| Balanced practice, mixed streets and actions | 79 (43.9%) | 24 | 23 | 33 | 21 |
| Balanced practice, always facing a flop bet | 82 (45.6%) | 0 | 56 | 0 | 42 |
| Natural shuffle, mixed streets and actions | 85 (47.2%) | 30 | 21 | 27 | 17 |

The balanced mixed sample dealt each position 30 times and each street 45 times. It offered 58 free checks. The fixed flop sample controlled for street and facing a bet. It had 36 misses, 54 draws, 54 pair-strength hands and 36 stronger holdings. Several factors changed together, including how many players remain in the pot, bet sizes, position and starting strength. This comparison checks practice variety and gives no guarantee about a particular session or solver accuracy.

Run from the project root after packaging. The regular test suite also exercises position rotation across all table sizes, board and card constraints, and representative hand categories.

```powershell
java -Xmx512m -cp "target/classes;target/test-classes" io.nolimit.MixBenchmark | Set-Content -Encoding ascii mix-local.csv
```
