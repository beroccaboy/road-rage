# Road Rage 0.5.0: phone test checklist

Passenger or pedestrian only. The driver takes no part. Count results; save no pictures and note no number plates.

Get the APK from the latest green "build" run on GitHub Actions (artifact road-rage-<commit>), unzip it and install RoadRage-0.5.0-debug.apk.

## New in 0.5.0: check first
1. **Cars are spotted at all** (new LiteRT 1.4.0 library). Point at traffic: boxes appear on cars within a second or two. If none ever appear, stop and report it.
2. **Back gesture** (Android 16): during a game, swipe back. The "leave this game?" question shows. Back again closes it. On the results screen, back leaves.
3. **Top bar on a 16:9 phone**: score, colour card and garage don't overlap.

## Colour (RR-016 and the white-car fix)
4. **The two white cars** from the first field test read White, not Grey.
5. **Slow pan past a bright wall** with a parked car: watch the car's colour label. Count any Grey/White switches. Expected: none, or one that stays.
6. **Silver and grey cars** in the same light: count how many read White by mistake.
7. **Overcast, then bright sun, then shade**: count White→Grey and Grey→White separately.
8. **Tunnel or car park entrance and exit** (passenger only): does colour recover within a few seconds after leaving?

## The rest
9. **Airplane mode**: the game plays normally.
10. **Camera permission**: deny it, then allow it from the prompt; the game recovers.
11. **Pause**: switch apps mid-game and come back; the timer was paused.
12. **Catch**: tap the middle of a target-colour car; it's tagged and can't be caught twice. Wrong colour taps don't break the streak.
13. **Golden car, bingo, badges, garage**: each shows and saves after closing the app.
14. **TalkBack**: menu buttons are read out.
15. **Reduce motion** (Android setting on): catch animations are calmer.
16. **Recent-apps screen**: the camera view is hidden.

Record: phone model, Android version, light, and the counts above.
