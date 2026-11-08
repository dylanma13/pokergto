# NoLimit

A local No-Limit Texas Hold’em trainer with a Java 21 poker engine and a TypeScript interface. Play a hand, check the decision that cost you the most, then try it against another opponent. You can start without an account. Progress stays in your browser.

[How the solver works](docs/ENGINE.md) · [Experiments and results](docs/BENCHMARKS.md) · [Deployment](docs/DEPLOYMENT.md)

![Playing a flop decision in the cutoff](docs/screens/trainer.png)

[Mobile table](docs/screens/phone.png) · [Hand analysis](docs/screens/review.png) · [Shove-or-fold chart](docs/screens/shove.png) · [Import](docs/screens/import.png)

## Run on Windows

Install JDK 21. From the Windows ZIP, extract the folder and double-click **Start-NoLimit.cmd**. It starts the bundled `run\NoLimit-7.jar`. Keep the console open and visit [127.0.0.1:8090](http://127.0.0.1:8090/). Stop the app with Ctrl+C.

To run your own source in VS Code, open the folder containing `pom.xml`. Install the Extension Pack for Java. In PowerShell, use the Maven wrapper from the project root.

```powershell
java -version
.\mvnw.cmd clean spring-boot:run
```

The first source build downloads Maven and dependencies. The static frontend and the precomputed equity data are included. You only need Node for frontend development.

**Upgrading from NoLimit 6** — Keep the same browser profile, address, port and private `data\replay.key`. If you extract to a new folder, copy that key before starting the new app. Replays and learned preferences depend on it. A CSV export records decisions and notes but cannot restore interactive replays. Keep keys and personal exports out of Git.

## Practice

- **Quick drill** gives you one decision. Random positions cycle through every seat for a given table size. Random streets cover all four streets every four drills. Balanced practice varies starting strength and draws. Natural shuffle removes hand selection.
- **Full hand** starts at the blinds. In Setup, choose coaching after each move or at the end. Step through the recap to see the table as it appeared at each decision.
- **Shove or fold** is a separate heads-up game with equal stacks from 2 to 30 BB at 14 preset depths. The button can shove or fold. The big blind can call or fold. Study any one of 169 hand classes in Range chart or start a 10-decision set.
- **Setup** supports 2–9 players in the regular game. Choose 10, 20, 30, 40, 50, 75, 100, 150, 200, 250, 300 or 500 BB. Set each opponent’s stack and style, the street, action, board, starting hand and bet tolerance. Choose a four-color deck if that makes suits easier to read.
- **Controls** use F to fold, C to check or call and R to bet or raise. Keys 1–4 select sizing presets when available. A raise is the total committed on this street. The optional 20-second timer never folds for you.

## Review

Open **Action frequencies & EV** for the value and frequency of each action. Open **Solver details** to inspect the training checkpoints. A deeper solve keeps your original grade. **Compare opponents** lets you change the assumed style or enter an exact holding such as `As Kd`. After a flop or turn, you can see how each possible next card changes your showdown equity.

Review tracks decisions, sessions, notes and saved hands. The practice queue shows up to five missed decisions at a time. Correct retries return after 1, 3, 7, 14 and then 30 days. Misses return after 10 minutes. Close estimates stay out of the queue.

The Nit, TAG, LAG, Calling station, Maniac and Recreational styles use your past actions. The GTO bot uses an independent search. Original regular practice decisions train the model. Imported hands, replays and restricted shove-or-fold decisions leave it alone.

## What the numbers mean

The Java engine implements hand evaluation, range weighting, regret minimization and online prediction in this repository. Heads-up showdown equity is exhaustive on every street. Three-way showdown equity is exhaustive after the flop. The restricted shove-or-fold and heads-up baseline river solvers measure a best-response gap within their game trees. Other betting strategies rely on sampled training, compressed hand information and limited sizes. Even an exact equity calculation leaves uncertainty about which hands an opponent would play.

The trainer uses practice chips and chip EV, without rake or tournament payouts. For a concrete check, set up a heads-up flop drill with a 10 BB opponent, 8 BB in the pot and a 6 BB bet. Choose A♠ K♠ on Q♠ J♠ T♠. Your equity is 100% and calling earns 14 BB compared with folding.

## Import hands

Open **Review → Import hands** and choose a PokerStars cash-game export or the [two-hand example](frontend/public/NoLimit-example.txt). The example adds five decisions to your statistics.

Use a UTF-8 English PokerStars or Zoom cash-game .txt file with 2–9 active players, a live button, ordinary small and big blinds, one board, the Dealt to line and the summary. Tournaments, antes, straddles, multiple runouts and other rooms are outside this parser. Each file can contain up to 1,000 hands and 5 MB. The app processes one hand at a time. You can stop after the current hand and select the file again. Previously saved hand numbers are skipped.

The server receives the hand text to check actions and grade each decision. It stores no raw history or screen names. The browser saves the hand number, anonymized decisions, grades and replay snapshots. Keep your original file. Dates in Review are import dates and imported decisions appear in the report. Imports leave the active hand and opponent learning untouched.

Bets and stacks round to 0.1 BB. Unrepresentable hands can be skipped. Grading ignores rake and assumes baseline ranges. Replay deals fresh hidden cards and future streets. The actual recorded actions remain available in the source timeline. A new drill suggested from an imported stack uses the closest preset.

## Development

Run the Java suite and package the server with `.\mvnw.cmd clean package`. To edit the UI use Node 24 and the commands below. The build replaces `src/main/resources/static` with a fresh export.

```powershell
cd frontend
npm.cmd ci
npm.cmd run build
cd ..
.\mvnw.cmd clean package
java -jar .\target\nolimit-7.0.0.jar
```

For hot reload, keep Spring running on port 8090, run `npm.cmd run dev` inside `frontend` and open [localhost:3000](http://localhost:3000/). It has separate browser storage. For the browser tests, build the JAR first. From `frontend` run `npx.cmd playwright install chromium` and `npx.cmd playwright test --workers=1`. The test server uses port 8093.

The [engine guide](docs/ENGINE.md) maps the project by source file. [Benchmarks](docs/BENCHMARKS.md) includes reproducible experiments for training, sampling, adaptive play and validation.

## Troubleshooting

- Check `java -version` and `$env:JAVA_HOME` if the launcher finds Java 8. Point both VS Code and the terminal to a JDK 21 installation.
- Stop an earlier instance before starting another. Changing `SERVER_PORT` also changes the browser storage location.
- A computer running the app at its loopback address is reachable only from that computer. The UI supports phone screens. A physical phone needs access to a shared server and will have a separate history.
- Clearing site storage, switching browser profiles or closing a private window removes access to the local history. Anyone using the same browser profile and address can see it.

The app runs locally by default. [Deployment instructions](docs/DEPLOYMENT.md) cover Docker, the production profile and an optional hosting configuration. No external solver, database or paid service is required.
