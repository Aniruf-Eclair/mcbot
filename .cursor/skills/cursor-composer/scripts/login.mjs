import { execSync, spawnSync } from "node:child_process";
import { existsSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const SDK_VERSION = "1.6.0";

function nodeOk(version) {
  const [major, minor] = version.split(".").map(Number);
  return major > 22 || (major === 22 && minor >= 13);
}

function findNode() {
  if (nodeOk(process.versions.node)) return process.execPath;
  const root = join(homedir(), ".nvm", "versions", "node");
  if (!existsSync(root)) return null;
  const matches = readdirSync(root)
    .filter((name) => name.startsWith("v") && nodeOk(name.slice(1)))
    .sort();
  const best = matches.at(-1);
  return best ? join(root, best, "bin", "node") : null;
}

const nodeBin = findNode();
if (!nodeBin) {
  console.error("Cursor SDK login needs Node >= 22.13");
  process.exit(1);
}
if (nodeBin !== process.execPath) {
  const relaunch = spawnSync(nodeBin, [fileURLToPath(import.meta.url), ...process.argv.slice(2)], {
    stdio: "inherit",
  });
  process.exit(relaunch.status ?? 1);
}

const runnerDir = join(homedir(), ".cursor", "sdk", "login-runner");
const statusOnly = process.argv.includes("--status");
const npmCache = join(homedir(), ".cursor", "sdk", "npm-cache");

mkdirSync(runnerDir, { recursive: true });
mkdirSync(npmCache, { recursive: true });
const pkgPath = join(runnerDir, "package.json");
if (!existsSync(pkgPath)) {
  writeFileSync(
    pkgPath,
    JSON.stringify({ name: "cursor-sdk-login-runner", private: true, type: "module" }, null, 2),
  );
}

const installedPkg = join(runnerDir, "node_modules", "@cursor", "sdk", "package.json");
const installedVersion = existsSync(installedPkg) ? JSON.parse(readFileSync(installedPkg, "utf8")).version : null;
if (installedVersion !== SDK_VERSION) {
  execSync(`npm install @cursor/sdk@${SDK_VERSION}`, {
    cwd: runnerDir,
    stdio: "inherit",
    env: { ...process.env, npm_config_cache: npmCache },
  });
}

const entry = join(runnerDir, "run-login.mjs");
writeFileSync(
  entry,
  `import { Cursor } from "@cursor/sdk";

const statusOnly = process.argv.includes("--status");

function publicStatus(status) {
  return {
    status: status?.status ?? "unknown",
    email: status?.email,
    apiKeyExpiresAtMs: status?.apiKeyExpiresAtMs,
  };
}

if (statusOnly) {
  console.log(JSON.stringify(publicStatus(await Cursor.auth.status())));
  process.exit(0);
}

const existing = await Cursor.auth.status();
if (existing?.status === "logged-in") {
  console.log(JSON.stringify(publicStatus(existing)));
  process.exit(0);
}

console.log("CURSOR_SDK_LOGIN_WAITING");
await Cursor.auth.login({
  apiKeyName: "mcbot-composer-local",
  onLoginUrl: (url) => {
    console.log(\`CURSOR_SDK_LOGIN_URL \${url}\`);
  },
});
console.log(JSON.stringify(publicStatus(await Cursor.auth.status())));
`,
);

const result = spawnSync(nodeBin, [entry, ...(statusOnly ? ["--status"] : [])], {
  cwd: runnerDir,
  stdio: "inherit",
});
process.exit(result.status ?? 1);
