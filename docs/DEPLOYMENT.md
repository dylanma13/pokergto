# Running NoLimit

Start with the [Windows instructions](../README.md). Java 21 serves the packaged frontend and API on 127.0.0.1 port 8090 by default. Any visitor who can reach the app can play immediately. All play uses practice chips. No database, identity provider, paid solver or public hosting is required.

## Local containers

Stop the desktop copy first. From the directory containing compose.yaml run these commands.

```powershell
docker compose up --build -d
docker compose logs -f app
```

Once Spring starts, Ctrl+C exits the log viewer. Visit [health](http://127.0.0.1:8090/healthz) and [the table](http://127.0.0.1:8090). Compose binds the app to loopback and maintains its key in a named volume. Use `docker compose stop` to stop it and `docker compose start` to resume. Keep the volume for later replays.

Browser data belongs to a profile and an origin, including the port number. Switching from a desktop JAR to a container at the same address shares the browser storage. Each installation has its own key by default. Use a separate port for experiments or preserve the same key. Avoid switching keys during an active hand.

The default Dockerfile compiles Java, runs tests and bundles the static export checked into the repository. Rebuild the frontend before building an image if you edit frontend source. To build with a locally packaged JAR instead, use the following commands.

```powershell
.\mvnw.cmd clean package
docker build -f Dockerfile.release -t nolimit:7 .
```

Both Dockerfiles run the app as UID 10001. Ensure that the app can write /app/data unless a key is configured in the environment. The .dockerignore files restrict the inputs to the build.

## Hosting later

The included render.yaml describes one optional Docker web service with automatic deployment disabled. It requests a free instance and generates a stable secret. Confirm availability, quotas and cold-start performance before provisioning. This project does not provision or publish anything automatically.

| Setting | Purpose |
| --- | --- |
| SPRING_PROFILES_ACTIVE=production | Bind to all container interfaces, respect the host's PORT, enable search limits and forwarded headers. |
| NOLIMIT_REPLAY_KEY | Supply a stable, random secret of at least 32 characters via the host's secret manager. All replicas must use the same value. Without it the service creates a binary key in data/replay.key. |
| NOLIMIT_THREADS | Solver worker threads per JVM, 1–8. Defaults to up to four. Use one on small instances. |
| SEARCH_SLOTS | Concurrent searches per process. The default is two. The hosting blueprint uses one to reduce peak memory. |
| PORT | HTTP listener in production. Defaults to 8090. |

A key contains no decisions or identity records. Losing it makes existing hidden hands, replay and model states unreadable. Preserve the original secret or binary key privately across restarts and upgrades. Never commit it or send it to clients. Browser history, local notes and visible grades remain readable after a key change. Starting a fresh deal resets incompatible learning state.

For public use, require HTTPS and a trusted reverse proxy that replaces forwarding headers. Restrict direct access to the backend. Add request size and rate limits at the edge. Production uses a per-process budget of 120 search requests per IP per minute and returns 429 with Retry-After on saturation. Keep tokens, payloads and private exports out of logs. Review the privacy notice and hosting terms before launch.

Verify /healthz, play through a full hand, inspect the chart and grade a nine-player spot. Restart the service and confirm that old replays work. Open a different browser profile and check that it starts empty. Measure memory and response times under expected load before opening access to others.
