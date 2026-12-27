# Speed review, December 2026

**The 10x was real.** Every time a window changed, Chrome scrolled or a second of Reward Time passed, EarnIt re-read everything the phone had done since midnight, once for each earn app in each Rule. More than half the work was Android clearing up the leftovers. It got slower as the day went on.

It's fixed. While you use the phone, EarnIt now does **7 times less processor work on an ordinary day and 11 to 28 times less on a very busy one**, and the block screen appears 1.5 to 4 times sooner. App start is 1.7 times faster, which is not 10x.

## Before and after

| | Before | After | Change |
|---|---|---|---|
| **Busy day, about 5,000 app switches** | | | |
| Locked app opens → block screen drawn | 1,416 ms | 354 ms | 4.0x faster |
| App start | 1,285 ms | 768 ms | 1.7x faster |
| Processor, scrolling in Chrome | 54,314 ms a minute | 4,880 | 11x less |
| Processor, spending Reward Time | 23,380 ms a minute | 826 | 28x less |
| Processor, switching apps | 47,830 ms a minute | 1,746 | 27x less |
| Processor, sitting at Home | 190 ms a minute | 185 | no real change |
| **Ordinary day, about 400 to 500 app switches** | | | |
| Locked app opens → block screen drawn | 528 ms | 347 ms | 1.5x faster |
| Processor, scrolling in Chrome | 39,908 ms a minute | 5,440 | 7x less |
| Processor, spending Reward Time | 5,542 ms a minute | 758 | 7x less |
| **Any day** | | | |
| Memory in the background | 40.5 MB | 29.8 MB | 26% less |
| Memory with the app open | 82.1 MB | 61.9 MB | 25% less |
| App file | 12.4 MB | 5.2 MB | 58% smaller |
| Page load with the Chrome extension | 113.9 ms | not changed | see below |

Middle value of 4 to 24 runs each, with the two builds taking turns. "Before" is the bug-fix branch with no speed work.

**How it was measured.** A release-type build with its own app id (`benchmark`) and five Rules, on an Android 16 emulator on a PC. Times on a phone will differ, so read the ratios, not the milliseconds.

**The extension was already fast.** A test page loaded in 103.2 ms with no extension, 109.5 ms with an empty one and 113.9 ms with EarnIt (75 loads each).

## Flame graph of the slowest path

![Scrolling in Chrome, before](docs/speed/scrolling-before.svg)

Scrolling a page in Chrome, before. Width is processor time. Left: Android clearing up memory. Right, in red: EarnIt counting the day's use again. [After, for comparison](docs/speed/scrolling-after.svg).

## Ranked list

Biggest first. Each change was measured alone, against the build just before it.

| # | What was slow | Change | Result | Kept |
|---|---|---|---|---|
| 1 | The whole day's app use was re-read for every earn app in every Rule, before every decision | Read it once, then only the last minute. A full re-read still happens every 10 minutes, after midnight and when the clock changes | Time to decide 314 → 153 ms. Block screen drawn 586 → 256 ms | Yes, `eef9afe` |
| 2 | A Calendar object was made for every minute of use, to see if a Rule was on | Work it out with plain numbers. Rules that are always on skip it | Scrolling 41,626 → 9,771 ms a minute (builds did not take turns). Block screen drawn 441 → 336 ms | Yes, `c0e8b31` |
| 3 | Progress was counted on every scroll and keystroke, even where nothing is locked | Once a second there. Locked apps and sites still get the full count every time | Scrolling 13,069 → 5,134 ms a minute | Yes, `297f127` |
| 4 | 93% of the app file was code, much of it unused | Remove unused code from the release build | File 12.4 → 5.2 MB. Memory in the background 39.0 → 28.9 MB | Yes, `ac25ce3` |
| 5 | Chrome's address bar was searched for up to three times per event | Once | Scrolling 19,082 → 14,038 ms a minute, and 20,686 → 18,038 in a second test | Yes, `3190cf4` |
| 6 | Saved Rules were decoded from text several times a second | Keep them until the text changes | Switching apps 1,936 → 1,505 ms a minute. Spending 978 → 806. No gain while scrolling | Yes, `3b9b87d` |
| 7 | The extension saves its totals every 5 seconds, even on pages in no rule | Save only when something changed | One check 3.7 → 3.3 ms, every 5 seconds | **No**: too small to notice |
| 8 | Android runs the app's code uncompiled at first | A startup profile, so Android compiles it at install | App start 22% faster in one test, 9% slower in a longer one | **No**: no real gain |
| 9 | More could be cut by letting the build tool rewrite the code too | Merge and inline classes | File 5.2 → 3.4 MB | **No**: crash details in the feedback form would lose their class names and line numbers |

## Did blocking stay as reliable?

Yes, on every check here. Run on the final code:

- 15 of 15 blocking checks, on both the debug build and the shrunk release-type build.
- 589 Android unit tests and 74 extension tests pass.
- Websites, full-screen video, in-app tabs, the notification shade, crashed earn apps and a missed plan with an alarm ringing all behave as they did before the speed work.
- 6 of 29 emulator tests fail, the same 6 as before any of this work.
- The words on 29 screens and the analytics events are the same with and without shrinking.

The first try at shrinking crashed the app at launch, so nothing was blocked. A build setting fixed it (`android.r8.strictFullModeForKeepRules=false`). Keep that line, and run the blocking checks on the shrunk build before each release.

**One result changes slightly.** On the night the clocks go back, the repeated hour now counts as use. The old code skipped it.

## Not measured

- **Battery drain.** An emulator has no real battery. Processor time stands in for it.
- **A real phone.** The connected Pixel was locked, then no longer connected, so nothing here was timed on it. Block delay needs its accessibility settings changed, so that was only ever going to be measured on the emulator.
- **Battery saver**, and phones from other makers that close background apps.
- **Live PostHog and Supabase.** Test builds had their networking pointed away from both, on purpose.

## Worth doing next, not done here

1. **Use a release-type build for daily use.** Developer builds, like the `internal` one, open in 2,091 ms against 925 ms for the release type (24 runs each, same code, measured on `debug`, which `internal` copies). Changing `internal` would also remove its developer tools, so that's a choice to make.
2. **Time it on a phone** with the benchmark app, which has its own app id and can sit next to the real one.

## Measure it again

```
./gradlew :app:assembleBenchmark
adb -s emulator-5554 install -r -g app/build/outputs/apk/benchmark/app-benchmark.apk
node scripts/speed-checks.mjs block 20      # also: start, cpu, memory
APP=com.kaleel.earnitv2.benchmark node scripts/blocking-checks.mjs
```
