# How RiverLab works

## Follow one decision

1. Start at `frontend/app/page.tsx`. The trainer posts configuration to `/api/deal` and sends a move with a hand ID and step to `/api/act`. Chip amounts on the wire are integer tenths of a big blind. The interface converts them to BB.
2. Read `TrainerApi.java`. A database transaction locks that player's active hand, checks the step and stores a snapshot with each report. Refreshing a page retrieves the server state. A replay restores the earlier state with a fresh ID. Hidden cards and the random seed stay on the server. Cards become visible at showdown for players still in the pot.
3. Read `Hand.java`. Seats follow the button clockwise. In heads-up play the button posts the small blind and acts first preflop. A pending flag tracks who must respond. A short all-in does not reopen action for a player who has already acted unless the cumulative increase reaches a full raise. Showdown slices the contributions into pots at each stack threshold, splits ties, and distributes odd chips starting left of the button. A hero fold ends the practice hand immediately.
4. Read `Cards.java`. Each of the 52 cards is an integer. Thirteen-bit rank masks track pairs, trips, quads and flushes. The highest category and ordered kickers form one integer comparison key. A wheel ranks below a six-high straight.
5. Follow `Coach.grade` into `StreetSolver.solve`. This is the boundary between the real hand and a separate mathematical game. The server grades the old state before advancing the table.

## The equity estimate

Equity is expected pot share if all live players reach showdown. Each trial draws the missing board and opponents' hole cards without replacement. A tie among k players contributes 1/k. The seed depends only on the acting player's cards and the public board, so reviews are repeatable. Reports use 8,000 trials, opponents use 450 and the range explorer uses 4,000 per starting class. Heads-up on the river, all 990 pairs of remaining cards are enumerated. These are uniform ranges, even after aggressive actions. Actual opponent cards are never passed to the estimator.

## The CFR+ game

The goal is to learn mixed strategies under imperfect information. There are two decision makers with 16 ordered private strength buckets each. An information set is keyed by the acting player's strength and public action history. The root chooses a legal passive action or one of several effective sizes. Facing a bet, the root can also fold. The field can call or fold to aggression. After a check, the field can check back or use one 65%-pot bet, capped by the effective stack. The root can then call or fold.

The mass of field bucket i with n opponents is ((i+1)/16)^n − (i/16)^n, the probability that the strongest of n independent uniform variables lands there. The observed equity selects the root bucket. Within that interval the showdown share is calibrated to reproduce the estimated equity on a call. Other equal-bucket matches split. This is a simplified payoff model, including in heads-up spots.

For contestable pot P, call C, total additional investment B and showdown share q, the root gets zero from folding, P when the field folds, q(P+C)−C from a call and q(P+2B−C)−B from a called raise. Prior contributions are sunk. The field minimizes this utility.

In each iteration the solver visits all 256 type pairs. It accumulates each action's advantage over the current policy, weighted by chance and the other player's reach. It clips cumulative regret to zero from below, normalizes positive regret and uses a uniform policy when all regrets vanish. The implementation updates both players after a full traversal. A delayed linear average weights each strategy by its owner's reach. Reviews use 360 iterations. Solver bots use 70. The returned gap measures one bucket's difference from its best root action against the average field policy. It is not a global exploitability certificate.

## Size grading and model limits

The grid uses approximately 33%, 67%, 100% and 150% of the pot after calling, plus an effective shove and a 2.5 BB preflop opening candidate where applicable. Sizes are clamped to legal limits and deduplicated. A model action is accepted at 4% frequency or within max(0.025 BB, 0.5% of the pot) of the highest model EV. Raises are compared by effective total size, including prior chips on this street. The tolerance applies around each accepted size. A custom amount uses the nearest qualifying model size in tolerance, otherwise the nearest size for the chosen action. EV loss is the difference between the best and mapped EV. A sizing miss can show zero estimated loss.

This solver does not solve unrestricted Hold’em. It leaves out future betting streets, independent multiway decisions, exact action-conditioned ranges, explicit positional continuation value, side-pot incentives, card removal between abstract types and an exact response to arbitrary sizes. These omissions can materially change the recommendation. Board texture enters through equity. Seat position changes action order and the observed state. A drill is a constructed decision with synthetic previous investments and may have no matching natural hand history. In short-stack drills sizes are capped. The 13×13 explorer displays equity, not solved ranges.

## Adaptation and persistence

The GTO profile samples the simplified solver policy. Six other profiles vary tightness, value thresholds and bluff rates. The server reads saved aggression frequency and a fold-rate proxy from the account at each deal. Ten prior observations centered at 30% smooth small samples. More aggression increases the bots' willingness to bluff-catch. More folds encourage bluffs. Replays and drills contribute to those statistics. Grading stays on the same baseline regardless of profile. This is statistical adaptation without a trained neural network.

Spring Security uses session cookies, CSRF protection and BCrypt password hashes. JDBC stores the active hand and per-decision snapshots as JSON and keeps scalar columns for history queries. Summaries include all recorded decisions. Graphs and street breakdowns reflect loaded rows, paged 100 at a time. Replays count as new practice hands. No real-money features are present.

## Verification

`PokerTest` checks all five-card category counts, seven-card subset comparisons, ties, payouts, short raises, calibration, size tolerance, hidden information and chip conservation. `TrainerApiTest` checks authentication, CSRF, redaction, ownership and duplicate submissions. The Playwright test covers signup, a nine-handed mobile drill, replay, sign-out, sign-in and desktop history.

For background, see Zinkevich et al., *Regret Minimization in Games with Incomplete Information* (2007) and Tammelin, *Solving Large Imperfect Information Games Using CFR+* (2014). The code implements its own restricted game.
