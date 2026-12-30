// node --test tools/release-files.test.mjs — the release files of the mod (manifest, notes, channels).
import { test } from "node:test";
import assert from "node:assert/strict";
import { buildManifest, changelogNotes, channel, isVersion, parseProperties, releaseBody } from "./release-files.mjs";

const CHANGELOG = `# Changelog

## Unreleased

## 0.3.0 — 2026-11-01

- Newer thing.

## 0.2.0 — 2026-10-02

- First public release.
- Ghost blocks.

## 0.1.0 — 2026-09-30

- Old.
`;

test("gradle.properties", () => {
  const p = parseProperties("# comment\r\nmod_version=0.2.0\nminecraft_version = 26.2\n\nfabric_api_version=0.160.0+26.2\n");
  assert.equal(p.mod_version, "0.2.0");
  assert.equal(p.minecraft_version, "26.2");
  assert.equal(p.fabric_api_version, "0.160.0+26.2");
});

test("notes of one version, not the next one's", () => {
  assert.equal(changelogNotes("0.2.0", CHANGELOG), "- First public release.\n- Ghost blocks.");
  assert.equal(changelogNotes("0.3.0", CHANGELOG), "- Newer thing.");
  assert.equal(changelogNotes("0.2", CHANGELOG), null, "0.2 isn't 0.2.0");
  assert.equal(changelogNotes("9.9.9", CHANGELOG), null);
  assert.equal(changelogNotes("0.2.0", CHANGELOG.replace(/\n/g, "\r\n")), "- First public release.\n- Ghost blocks.");
});

test("versions and channels", () => {
  assert.ok(isVersion("0.2.0") && isVersion("1.0.0-beta.2"));
  assert.ok(!isVersion("v0.2.0") && !isVersion("0.2"));
  assert.equal(channel("0.2.0"), "beta");
  assert.equal(channel("1.0.0"), "release");
  assert.equal(channel("1.1.0-beta.1"), "beta");
  assert.equal(channel("1.1.0-alpha.1"), "alpha");
});

test("manifest the website reads: a file for every Minecraft version, the newest first", () => {
  const build = (mc, game, java, api) => ({
    props: { minecraft_version: mc, game_versions: game, java_version: java, loader_min: "0.19.0", fabric_api_min: api },
    jar: { name: `mcplanner-1.0.0+mc${mc}.jar`, size: 440000, sha1: "a".repeat(40), sha512: mc.replace(/\D/g, "").padEnd(128, "b") },
  });
  const builds = [build("1.21.11", "1.21.11", "21", "0.141.7"), build("26.2", "26.2", "25", "0.160.0"), build("26.4.1", "26.4,26.4.1", "25", "0.170.1")];
  const m = buildManifest({ version: "1.0.0", tag: "v1.0.0", repo: "lab-43/mc-planner-mod", builds, notes: "- First.", modrinth: "https://modrinth.com/mod/mc-planner", date: new Date("2026-10-02T10:00:00Z") });
  assert.equal(m.version, "1.0.0");
  assert.equal(m.channel, "release");
  assert.deepEqual(m.minecraft, ["26.4", "26.2", "1.21.11"]);
  assert.deepEqual(m.files.map((f) => f.minecraft), [["26.4", "26.4.1"], ["26.2"], ["1.21.11"]]);
  assert.deepEqual(m.files[2].requires, { fabricLoader: ">=0.19.0", fabricApi: ">=0.141.7", java: 21 });
  assert.equal(m.files[1].url, "https://github.com/lab-43/mc-planner-mod/releases/download/v1.0.0/mcplanner-1.0.0%2Bmc26.2.jar");
  assert.equal(m.file.name, "mcplanner-1.0.0+mc26.4.1.jar", "the one file older websites read is the newest Minecraft's");
  assert.equal(m.page, "https://github.com/lab-43/mc-planner-mod/releases/tag/v1.0.0");
  assert.equal(m.date, "2026-10-02T10:00:00.000Z");
  const body = releaseBody(m);
  assert.match(body, /^- First\./);
  for (const f of m.files) assert.ok(body.includes(f.name) && body.includes(f.sha512), `${f.name} is in the release text`);
  assert.match(body, /free for everybody and checks no MC Planner plan/, "the release text says the mod is free");
  assert.doesNotMatch(body, /active MC Planner plan|7-day trial|Cloud, Team/, "never that a plan is needed (Mojang's usage guidelines)");
  assert.match(body, /Not an official Minecraft product/);
  assert.match(body, /modrinth\.com\/mod\/mc-planner/);
  assert.equal(buildManifest({ version: "0.2.0", tag: "v0.2.0", repo: "x/y", builds, notes: "n" }).modrinth, undefined, "no Modrinth link until there is one");
});
