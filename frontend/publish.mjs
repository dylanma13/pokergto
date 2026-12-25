import { cpSync, existsSync, rmSync } from "node:fs";
import { resolve } from "node:path";
const target = resolve("../src/main/resources/static");
if (!existsSync("out/index.html") || !existsSync("../pom.xml"))
  throw new Error("Build output missing");
rmSync(target, { recursive: true, force: true });
cpSync("out", target, { recursive: true });
