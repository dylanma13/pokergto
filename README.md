# RiverLab

A local No-Limit Texas Hold’em practice website. Java 21 and Spring Boot run the game, handle player accounts and serve a prebuilt Next.js interface. The archive includes the complete project source and a ready-to-run JAR.

## Windows quick start

1. Extract the entire ZIP to a writable folder such as `C:\Projects\RiverLab`. Open the folder containing `pom.xml`.
2. In IntelliJ IDEA choose **File → Open**, select that folder and load the Maven project. Trust the project only after reviewing its source.
3. Open **File → Project Structure → Project → SDK**. Choose JDK 21, or select **Download JDK** and choose Eclipse Temurin 21. Allow Maven to finish downloading the dependencies on the first import.
4. Open `src/main/java/io/riverlab/RiverLab.java`. Click the green triangle beside `main` and choose **Run**. Keep the working directory at the project root.
5. Once the console says **Started RiverLab**, open [http://127.0.0.1:8090](http://127.0.0.1:8090). Click **Create account**. Pick a username with 3–24 letters, digits or underscores and a new password with at least 8 characters.

**Quick launch without IntelliJ** — If Java 21 is on your Windows PATH or in JAVA_HOME, double-click `Start-RiverLab.cmd`. It uses the bundled `run/RiverLab.jar` and runs offline. Changes to source files only take effect when you run from IntelliJ or rebuild. Run just one copy at a time. The launcher is included in the ZIP with its prebuilt JAR.

**Your progress** — Keep the `data` folder next to `pom.xml`. H2 creates it automatically on the first run. Accounts, active hands, opponents’ inputs and reviews persist on this computer. Back up that folder with the app stopped. Use a separate practice password. There is no email recovery. Keep this folder private because it contains player data, password hashes and hidden hands.

## First training session

- Select **Play a hand** to start on the button in a six-player, 100 BB game. Choose **Table settings** for a different position, player count, starting stack or opponent pool. Mixed stacks draw independently for each opponent.
- For a repeatable decision select **Single decision**, two players, River and Facing bet. Enter `As Kh` for your hole cards and `Ks 9d 6c 3s 2h` for the board. Leave the card fields empty for new random cards on every deal.
- Set a size using the number field, slider or presets. Raises use your total commitment for this street. Presets add a fraction of the pot after calling. The size tolerance is adjustable from 0% to 40%.
- Review EV, estimated strategy frequencies and equity after acting. On phones the review appears below the controls. In full hands the table moves to the next decision while the panel describes your last move.
- **History** lists saved decisions. Open a row to see the original state and replay it. Replaying or dealing replaces the current hand. Existing decisions remain in history. **Ranges** compares all 169 starting classes at a selected table size.

## Developing on Windows

The bundled Maven wrapper downloads Maven automatically. In a PowerShell terminal at the project root with JDK 21 available, run the following commands.

```powershell
.\mvnw.cmd clean package
java -jar .\target\riverlab-1.0.0.jar
```

The Java tests run during packaging. For a separate test run use `.\mvnw.cmd test`. The prebuilt frontend is in `src/main/resources/static`. Edit the TypeScript and CSS under `frontend/app`. After frontend changes, install Node.js 24 and rebuild from the root.

```powershell
cd frontend
npm ci
npm run build
cd ..
.\mvnw.cmd clean package
```

The frontend build replaces the generated static directory. To work with hot reload, keep Spring running on 8090 and run `npm run dev` from `frontend`. Open [http://localhost:3000](http://localhost:3000). The development server proxies API calls. For the browser test, first package the JAR, then run `npx playwright install chromium` and `npx playwright test` inside `frontend`. It uses port 8093 and an independent in-memory database.

## Optional PostgreSQL

No Docker installation is needed for the default H2 setup. For a separate PostgreSQL database, install Docker Desktop, copy `.env.example` to `.env`, and set a unique random POSTGRES_PASSWORD before first use. From PowerShell run the following commands.

```powershell
docker compose up -d --wait
$env:DB_URL = "jdbc:postgresql://127.0.0.1:5432/poker"
$env:DB_USER = "poker"
$env:DB_PASSWORD = (Get-Content .env | Where-Object { $_ -match '^POSTGRES_PASSWORD=' }) -replace '^POSTGRES_PASSWORD=', ''
.\mvnw.cmd spring-boot:run
```

You can also enter DB_URL, DB_USER and DB_PASSWORD in the IntelliJ run configuration. Compose stores its data in a named volume. Stop it with `docker compose stop`. The databases have independent accounts. Changing the connection does not migrate progress. Keep H2 for local use and create a dedicated least-privilege database role for any future deployment.

## Troubleshooting

- Missing Java or an unsupported class version means the selected JDK is too old. Check `java -version`, the IntelliJ Project SDK and Maven runner JDK. A JDK downloaded inside IDEA may only be visible to IDEA.
- If port 8090 is occupied, stop the previous instance. Alternatively set SERVER_PORT to 8091 in the run configuration and open the matching address. A second instance cannot open the same H2 file.
- A missing home page usually means the wrong folder was imported or `src/main/resources/static` was omitted. Extract the full archive or rebuild the frontend.
- Localhost works on the computer running the server. Mobile layouts work in responsive mode. A phone needs a shared server with appropriate networking and HTTPS to access that same account.

## Scope

Read [How the engine works](docs/ENGINE.md) before describing results. The Java solver implements CFR+ for a small, abstract game. Strategy recommendations and EV loss are model estimates. The full-hand simulator supports more actions and players than this model solves. This project uses practice chips only. No payment provider, paid API or external solver is required.

This release runs locally. Public hosting, email recovery and production operations are outside the release. Before offering public access, configure TLS, secure cookies, resource and request limits, backups, managed secrets and a persistent database. The included Dockerfile packages the static assets already in the repository. GitHub Actions configuration runs the build and tests when pushed to a repository with Actions enabled.
