// Blocking checks that need a real Android system: node scripts/blocking-checks.mjs
// Runs on an emulator only. It replaces the debug app's Rules and balance there, so never point it at a phone in use.
// Needs a Google-image emulator (Clock, Phone and Contacts apps), and app + Usage Access:
//   ./gradlew :app:assembleDebug && adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
// APP=com.kaleel.earnitv2.benchmark checks the benchmark build instead, which is shrunk like the released app.
import { execFileSync } from "node:child_process";

const serial = process.env.EMULATOR ?? "emulator-5554";
if (!serial.startsWith("emulator-")) throw new Error("Emulator only: this overwrites Rules and Reward Time.");
const adb = process.env.ADB ?? `${process.env.ANDROID_HOME ?? `${process.env.LOCALAPPDATA}/Android/Sdk`}/platform-tools/adb`;
const app = process.env.APP ?? "com.kaleel.earnitv2";
const debuggable = !app.endsWith(".benchmark");
const clock = ["com.google.android.deskclock", "Clock"];
const contacts = ["com.google.android.contacts", "Contacts"];
const phone = ["com.google.android.dialer", "Phone"];
const maps = ["com.google.android.apps.maps", "Maps"];

const shell = (command, input) => execFileSync(adb, ["-s", serial, "shell", command], { input, encoding: "utf8", stdio: ["pipe", "pipe", "ignore"] }).trim();
const quiet = (command) => { try { return shell(command); } catch { return ""; } };
const wait = (seconds) => new Promise((done) => setTimeout(done, seconds * 1000));
const front = () => quiet("dumpsys activity activities | grep -m1 topResumedActivity").replace(/.*u0 | t\d+}.*/g, "");
const home = () => quiet("input keyevent HOME");
const open = ([id]) => quiet(`monkey -p ${id} -c android.intent.category.LAUNCHER 1`);
const minuteNow = () => { const [h, m] = shell("date +%H:%M").split(":").map(Number); return h * 60 + m; };

const service = (on) => {
  quiet(`settings put secure enabled_accessibility_services ${on ? `${app}/com.kaleel.earnitv2.EarnItAccessibilityService` : '""'}`);
  if (on) quiet("settings put secure accessibility_enabled 1");
};
/** The benchmark build can't be opened with run-as; it has a receiver that only adb may call. */
const receiver = (args) => quiet(`am broadcast --include-stopped-packages -n ${app}/com.kaleel.earnitv2.BenchmarkDataReceiver ${args}`);
const save = (name, body) => {
  const xml = `<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>${body}</map>\n`;
  if (debuggable) shell(`run-as ${app} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/${name}.xml'`, xml);
  else receiver(`--es name ${name} --es body ${Buffer.from(xml).toString("base64")}`);
};
const ledger = (key) => {
  const saved = debuggable ? quiet(`run-as ${app} cat shared_prefs/earnit_reward_ledger.xml`)
    : Buffer.from(/data="([^"]*)"/.exec(receiver("--es name earnit_reward_ledger"))?.[1] ?? "", "base64").toString();
  return Number(new RegExp(`${key}" value="(\\d+)`).exec(saved)?.[1] ?? 0);
};
const spent = () => ledger("reward_consumed_seconds"), issued = () => ledger("reward_issued_seconds");

/** One Rule in the app's own stored format, plus how many seconds of Reward Time it has left. */
async function rule({ type, blocked, start = 0, end = 1440, seconds = 0, earnApp = maps, madeAt = 0 }) {
  service(false); quiet(`am force-stop ${app}`); home();
  const list = (apps) => apps.map((a) => a.join("\t")).join("\n");
  const earn = type === "EarnRewardTime" ? [earnApp] : [];
  const fields = ["check", ...(earn[0] ?? ["", ""]), list(blocked), "2", "1,2,3,4,5,6,7", start, end, "true", type, list(earn), "", `${start}-${end}`, "v1", "1", "None", "false", ""];
  save("earnit_rule", `<string name="rules">${fields.map((f) => encodeURIComponent(f).replace(/%20/g, "+")).join("&#31;")}</string><boolean name="rules_initialized" value="true" />`);
  const signature = [type, earn.map((a) => a[0]), blocked.map((a) => a[0]).sort(), 2, "1,2,3,4,5,6,7", `${start}-${end}`, ""].join("|");
  save("earnit_reward_ledger", `<string name="check_accounting_day">${shell("date +%Y%m%d")}</string><string name="check_rule_signature">${signature}</string>` +
    `<long name="check_productive_credited_seconds" value="${seconds * 5}" /><long name="check_reward_issued_seconds" value="${seconds}" /><long name="check_reward_consumed_seconds" value="0" />` +
    (madeAt ? `<long name="check_earns_from" value="${madeAt}" />` : ""));
  service(true); await wait(4);
}

let failed = 0;
const check = (name, pass, detail = "") => { if (!pass) failed++; console.log(`${pass ? "PASS" : "FAIL"} ${name}${detail && ` (${detail})`}`); };
const blocked = () => front().includes("BlockedActivity");

const wasAutoTime = quiet("settings get global auto_time");
quiet("input keyevent KEYCODE_WAKEUP"); quiet("wm dismiss-keyguard");
quiet(`appops set ${app} android:get_usage_stats allow`);
for (const name of ["POST_NOTIFICATIONS", "READ_SMS", "READ_CONTACTS", "WRITE_CONTACTS"]) quiet(`pm grant ${contacts[0]} android.permission.${name}`); // or it opens behind a question

await rule({ type: "ScheduledBlock", blocked: [clock, phone] });
open(clock); await wait(3); check("a locked app is blocked", blocked(), front());
service(false); home(); open(clock); await wait(8); service(true); await wait(5);
check("an app already open is blocked when EarnIt turns on or updates", blocked(), front());
for (let i = 1; i <= 4; i++) {
  home(); await wait(4); open(clock); await wait(1); home(); await wait(0.3); open(clock); await wait(5);
  check(`reopening quickly is blocked, try ${i}`, blocked(), front());
}
home(); await wait(2); quiet("am start -a android.intent.action.DIAL -d tel:5551234"); await wait(3);
check("the phone app is never blocked", front().includes("dialer"), front());

home(); open(contacts); await wait(12); home(); await wait(2);
await rule({ type: "EarnRewardTime", blocked: [clock], earnApp: contacts, madeAt: Number(shell("date +%s%3N")) });
open(clock); await wait(4); check("a rule isn't paid for time before it was made", blocked() && issued() === 0, `earned ${issued()} s`);
home(); open(contacts); await wait(22); home(); await wait(2); open(clock); await wait(2);
check("it is paid for time after", issued() >= 3 && issued() <= 6, `22 s at 10:2 earned ${issued()} s`);

home(); quiet("settings put global auto_time 0");
const day = 86_400_000, now = Number(shell("date +%s%3N"));
quiet(`cmd alarm set-time ${now - day}`); const moved = Number(shell("date +%s%3N")) - now;
open(clock); await wait(4); check("still blocked with the clock moved back a day", moved < -day / 2 && blocked(), `moved ${Math.round(moved / 1000)} s`);
quiet(`cmd alarm set-time ${Number(shell("date +%s%3N")) + day}`); if (wasAutoTime === "1") quiet("settings put global auto_time 1");

const start = minuteNow() + 2;
if (start < 1435) {
  await rule({ type: "ScheduledBlock", blocked: [clock], start, end: start + 4 });
  open(clock); await wait(3); check("open before its schedule starts", front().includes("DeskClock"), front());
  while (minuteNow() < start) await wait(2);
  await wait(8); check("blocked within 8 s of its schedule starting", blocked(), front());
}

await rule({ type: "EarnRewardTime", blocked: [clock, contacts], seconds: 300 });
const cost = async (seconds) => { const before = spent(); await wait(seconds); return spent() - before; };
open(contacts); await wait(4); let used = await cost(8); check("Reward Time is spent in a locked app", used >= 6 && used <= 10, `8 s cost ${used}`);
quiet("cmd statusbar expand-notifications"); await wait(9); quiet("cmd statusbar collapse"); await wait(2);
used = await cost(8); check("still spent after the notification shade closes", used >= 6 && used <= 10, `8 s cost ${used}`);
home(); await wait(2); used = await cost(6); check("not spent at Home", used === 0, `6 s cost ${used}`);
open(contacts); await wait(4); const before = spent(); quiet("input keyevent KEYCODE_SLEEP"); await wait(20); quiet("input keyevent KEYCODE_WAKEUP"); await wait(2);
used = spent() - before; check("not spent while the phone sleeps", used <= 5, `20 s asleep cost ${used}`);
quiet("wm dismiss-keyguard"); await wait(2); used = await cost(8); check("spent again once it wakes", used >= 6 && used <= 10, `8 s cost ${used}`);

await rule({ type: "EarnRewardTime", blocked: [clock], seconds: 8 });
open(clock); await wait(14); check("blocked when Reward Time runs out", blocked() && spent() === 8, `spent ${spent()} of 8, ${front()}`);

home(); service(false);
console.log(failed ? `${failed} failed` : "All passed"); process.exitCode = failed ? 1 : 0;
