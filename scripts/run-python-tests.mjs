import { existsSync } from "node:fs";
import { homedir } from "node:os";
import { delimiter, join, resolve } from "node:path";
import { spawnSync } from "node:child_process";

const candidates = [
  process.env.WOYENGI_PYTHON,
  process.platform === "win32"
    ? join(
        homedir(),
        ".cache",
        "codex-runtimes",
        "codex-primary-runtime",
        "dependencies",
        "python",
        "python.exe",
      )
    : undefined,
  "python3",
  "python",
].filter(Boolean);

let python;
for (const candidate of candidates) {
  if (candidate.includes("/") || candidate.includes("\\")) {
    if (!existsSync(candidate)) continue;
  }
  const probe = spawnSync(candidate, ["--version"], { timeout: 5_000, stdio: "ignore" });
  if (probe.status === 0) {
    python = candidate;
    break;
  }
}

if (python === undefined) {
  process.stderr.write(
    "Python 3 was not found. Set WOYENGI_PYTHON to a Python 3 executable.\n",
  );
  process.exit(1);
}

const testDirectories = [
  "packages/sdk-python/tests",
  "packages/predictive-sdk/android/tools/tests",
];

// unittest discovery adds the selected tests directory, not its parent, to
// sys.path. Expose the Android tools directory so its sibling module
// latency_summary is importable in the same way in local and CI execution.
const androidToolsDirectory = resolve("packages/predictive-sdk/android/tools");
const pythonPath = [
  androidToolsDirectory,
  process.env.PYTHONPATH,
].filter(Boolean).join(delimiter);
const testEnvironment = { ...process.env, PYTHONPATH: pythonPath };

for (const testDirectory of testDirectories) {
  process.stdout.write(`\nRunning Python tests: ${testDirectory}\n`);
  const result = spawnSync(
    python,
    ["-m", "unittest", "discover", "-s", testDirectory, "-v"],
    { stdio: "inherit", env: testEnvironment },
  );
  if (result.status !== 0) {
    process.exit(result.status ?? 1);
  }
}
