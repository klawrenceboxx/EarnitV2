// Speed measurements: node scripts/speed-checks.mjs <start|block|cpu|memory|load|setup> [runs]
// Uses the benchmark build (a release build with its own app id), so it never touches a real install.
//   ./gradlew :app:assembleBenchmark && adb -s <serial> install -r app/build/outputs/apk/benchmark/app-benchmark.apk
// "block" and "cpu" switch EarnIt's Accessibility service on, replacing the list, so they run on an emulator only.
import { execFileSync } from "node:child_process";

const serial = process.env.DEVICE ?? "emulator-5554";
const adb = process.env.ADB ?? `${process.env.ANDROID_HOME ?? `${process.env.LOCALAPPDATA}/Android/Sdk`}/platform-tools/adb`;
const app = process.env.APP ?? "com.kaleel.earnitv2.benchmark";
const code = "com.kaleel.earnitv2";
const [what, count] = process.argv.slice(2);
const emulatorOnly = () => { if (!serial.startsWith("emulator-")) throw new Error(`"${what}" changes Accessibility settings: emulator only.`); };

const shell = (command) => { try { return execFileSync(adb, ["-s", serial, "shell", command], { encoding: "utf8", maxBuffer: 1e8, stdio: ["ignore", "pipe", "ignore"] }).trim(); } catch (e) { return String(e.stdout ?? "").trim(); } };
const wait = (seconds) => new Promise((done) => setTimeout(done, seconds * 1000));
const median = (values) => { const s = [...values].sort((a, b) => a - b), m = s.length >> 1; return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2; };
const report = (name, values, unit = "ms") => console.log(`${name}: median ${median(values)} ${unit}, range ${Math.min(...values)}-${Math.max(...values)}, ${values.length} runs`);
const home = () => shell("input keyevent HOME");
const pid = () => shell(`pidof ${app}`).split(" ")[0];

const save = (name, body) => {
  const xml = `<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>${body}</map>\n`;
  shell(`am broadcast -n ${app}/${code}.BenchmarkDataReceiver --es name ${name} --es body ${Buffer.from(xml).toString("base64")}`);
};
const service = (on) => {
  shell(`settings put secure enabled_accessibility_services ${on ? `${app}/${code}.EarnItAccessibilityService` : '""'}`);
  if (on) shell("settings put secure accessibility_enabled 1");
};

const clock = ["com.google.android.deskclock", "Clock"], contacts = ["com.google.android.contacts", "Contacts"];
const calendar = ["com.google.android.calendar", "Calendar"], settings = ["com.android.settings", "Settings"], maps = ["com.google.android.apps.maps", "Maps"];
const photos = ["com.google.android.apps.photos", "Photos"], youtube = ["com.google.android.youtube", "YouTube"], messages = ["com.google.android.apps.messaging", "Messages"];
const allDay = "0-1440", week = "1,2,3,4,5,6,7";
const list = (apps) => apps.map((a) => a.join("\t")).join("\n");
function rule({ id, type, earn = [], need = [], blocked, sites = [] }) {
  const fields = [id, ...(earn[0] ?? ["", ""]), list(blocked), "2", week, 0, 1440, "true", type, list(earn), need.map((a) => [...a, 36_000].join("\t")).join("\n"), allDay, ["v1", ...sites].join("\n"), "1", "None", "false", ""];
  return fields.map((f) => encodeURIComponent(f).replace(/%20/g, "+")).join("&#31;");
}
/** Five Rules of an ordinary heavy user. Clock is out of Reward Time, or has an hour left. */
async function setup(clockSeconds) {
  const first = { id: "a", type: "EarnRewardTime", earn: [calendar, settings, maps], blocked: [clock, contacts], sites: ["youtube.com", "reddit.com"] };
  service(false); await wait(1);
  save("earnit_rule", `<string name="rules">${[
    rule(first),
    rule({ id: "b", type: "EarnRewardTime", earn: [calendar, maps], blocked: [youtube], sites: ["instagram.com"] }),
    rule({ id: "c", type: "EarnRewardTime", earn: [settings, messages], blocked: [photos] }),
    rule({ id: "d", type: "CompleteToUnlock", need: [calendar, maps], blocked: [youtube], sites: ["x.com"] }),
    rule({ id: "e", type: "ScheduledBlock", blocked: [photos], sites: ["tiktok.com"] }),
  ].join("&#30;")}</string><boolean name="rules_initialized" value="true" />`);
  await wait(1);
  const ids = (apps) => apps.map((a) => a[0]);
  const signature = [first.type, ids(first.earn).sort(), ids(first.blocked).sort(), 2, week, allDay, "", first.sites.sort()].join("|");
  save("earnit_reward_ledger", `<string name="a_accounting_day">${shell("date +%Y%m%d")}</string><string name="a_rule_signature">${signature}</string>` +
    `<long name="a_productive_credited_seconds" value="80000" /><long name="a_reward_issued_seconds" value="100000" /><long name="a_reward_consumed_seconds" value="${100_000 - clockSeconds}" />`);
  await wait(1);
  save("earnit_setup", `<boolean name="onboarding_seen" value="true" />`);
  await wait(1);
  shell(`appops set ${app} android:get_usage_stats allow`);
}

/** Milliseconds from the locked app being in front to EarnIt asking for its block screen, and to that screen being drawn. */
async function blockDelay(runs) {
  emulatorOnly(); await setup(0); service(true); await wait(6);
  const asked = [], drawn = [];
  for (let i = 0; i < runs + 2; i++) {
    home(); await wait(4);
    shell("logcat -b events,system -c"); shell(`am start -n ${clock[0]}/com.android.deskclock.DeskClock`); await wait(3);
    const lines = shell("logcat -b events,system -d -v epoch").split("\n");
    const at = (match) => { const line = lines.find((l) => match.test(l)); return line && Number(line.trim().split(/\s+/)[0]) * 1000; };
    const front = at(/wm_on_resume_called.*DeskClock/), ask = at(/START u0 .*BlockedActivity/), done = at(/Focus entering .*BlockedActivity/);
    if (!front || !ask || !done) { console.log(`run ${i}: no block screen seen`); continue; }
    if (i >= 2) { asked.push(Math.round(ask - front)); drawn.push(Math.round(done - front)); } // The first two warm up.
  }
  report("Locked app in front -> EarnIt decides", asked); report("Locked app in front -> block screen drawn", drawn);
  console.log(asked.join(" "), "|", drawn.join(" "));
}

async function coldStart(runs) {
  if (serial.startsWith("emulator-")) { await setup(0); service(false); }
  const times = [];
  for (let i = 0; i < runs + 2; i++) {
    home(); await wait(1); shell(`am force-stop ${app}`); await wait(1.5);
    const total = Number(/TotalTime: (\d+)/.exec(shell(`am start -W -n ${app}/${code}.MainActivity`))?.[1]);
    if (i >= 2 && total) times.push(total);
    await wait(1.5);
  }
  report("Cold start to first frame", times); console.log(times.join(" ")); home();
}

/** Processor time used by EarnIt, in ms per minute. A stand-in for battery, which an emulator can't measure. */
async function cpu(runs) {
  emulatorOnly();
  const ticks = () => { const f = shell(`cat /proc/${pid()}/stat`).replace(/.*\) /, "").split(" "); return (Number(f[11]) + Number(f[12])) * 10; };
  const scenes = {
    "At Home, nothing happening": { seconds: 60, start: home },
    "In a reward app, spending": { seconds: 30, start: () => shell(`am start -n ${contacts[0]}/com.android.contacts.activities.PeopleActivity`) },
    "Switching apps every 1.5 s": { seconds: 30, start: home, each: (i) => shell(`am start -n ${i % 2 ? "com.android.settings/.Settings" : "com.google.android.calendar/com.android.calendar.AllInOneActivity"}`), every: 1.5 },
    "Scrolling a free page in Chrome": { seconds: 30, start: () => shell("am start -a android.intent.action.VIEW -d http://free.test/a -p com.android.chrome"), each: (i) => shell(`input swipe 540 ${i % 2 ? "700 540 1700" : "1700 540 700"} 300`), every: 0.6 },
  };
  for (const [name, scene] of Object.entries(scenes)) {
    if (process.env.SCENE && !name.includes(process.env.SCENE)) continue;
    const used = [];
    for (let r = 0; r < runs; r++) {
      home(); await setup(3600); service(true); await wait(5); scene.start(); await wait(6);
      const from = ticks(), began = Date.now();
      for (let i = 0; Date.now() - began < scene.seconds * 1000; i++) { const next = began + (i + 1) * (scene.every ?? 1) * 1000; if (scene.each) scene.each(i); await wait(Math.max(0, next - Date.now()) / 1000); }
      used.push(Math.round((ticks() - from) * 60_000 / (Date.now() - began)));
    }
    report(name, used, "ms of processor per minute"); console.log(used.join(" "));
  }
}

async function memory(runs) {
  emulatorOnly(); const app_ = [], service_ = [];
  const pss = () => Number(/TOTAL PSS:\s+(\d+)/.exec(shell(`dumpsys meminfo ${app}`))?.[1]);
  for (let i = 0; i < runs; i++) {
    home(); await setup(3600); service(true); await wait(8); service_.push(pss());
    shell(`am start -W -n ${app}/${code}.MainActivity`); await wait(6); app_.push(pss());
  }
  report("Memory, service only", service_, "KB"); report("Memory, app open", app_, "KB"); console.log(service_.join(" "), "|", app_.join(" "));
}

/** Fills today with app switches, as a phone in use would have. */
async function load(target) {
  emulatorOnly(); service(false);
  const seen = () => Number(shell("dumpsys usagestats | sed -n '/Last 24 hour events/,/In-memory daily stats/p' | grep -c type=ACTIVITY_RESUMED"));
  const screens = ["com.android.settings/.Settings", "com.google.android.calendar/com.android.calendar.AllInOneActivity", "com.google.android.contacts/com.android.contacts.activities.PeopleActivity", "com.google.android.deskclock/com.android.deskclock.DeskClock"];
  for (let now = seen(); now < target; now = seen()) {
    console.log(`${now} of ${target}`);
    shell(`for i in $(seq 1 25); do ${screens.map((s) => `cmd activity start-activity -n ${s} >/dev/null 2>&1; sleep 0.25`).join("; ")}; done`);
  }
  home();
}

if (what === "start") await coldStart(Number(count ?? 20));
else if (what === "block") await blockDelay(Number(count ?? 20));
else if (what === "cpu") await cpu(Number(count ?? 5));
else if (what === "memory") await memory(Number(count ?? 5));
else if (what === "load") await load(Number(count ?? 1500));
else if (what === "setup") await setup(Number(count ?? 0));
else console.log("start | block | cpu | memory | load | setup");
