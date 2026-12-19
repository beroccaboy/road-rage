# Road Rage 0.5.0 (one player)

A passenger (or a walker standing still well back from the road) points the phone at traffic.
The game calls a colour; tap the middle of a car that colour to catch it into your collection.
Every catch brings a new colour, rare colours score more, and each round lasts 30 seconds.
"Try it with pretend traffic" plays the same game on a drawn road, with no camera.

## Privacy
- Only permission: CAMERA. No INTERNET permission, so nothing can leave the phone.
- Frames are processed in memory and dropped. No images, video or number plates are read or stored.
- Cars are told apart only by where they are on screen from frame to frame.

## How it works
- `src/app/roadrage/core`: plain Java game rules, colour reading, tracking, scoring (tested on a desktop JVM).
- `src/app/roadrage/android`: camera (android.hardware.Camera), TensorFlow Lite detector, drawing, screens.
- Detector: EfficientDet-Lite1 (COCO, Apache 2.0) via LiteRT 1.4.0, the new name for TensorFlow Lite (Apache 2.0). Vehicle classes: car, motorcycle, bus, truck.
- Colour: the middle band of each car's box votes per pixel (HSV rules); saturated paint counts more than glass and shadow.

## Look and sound (0.4.0)
All art and sound are made in this project, so nothing needs a licence:
- `Skin.java` holds the colours, type and drawing helpers; `Scene.java` draws the cartoon street.
- The menu, game, end-of-trip and garage screens are drawn in code (`MenuView`, `GameView`, `GarageView`).
- Sounds are synthesised by `tools/sounds/make_sounds.py` into `res/raw/`.
- The app icon and splash logo come from `tools/preview/.../IconRender.java` plus `tools/icons/make_icons.py`.
- `tools/preview/render.sh <dir>` renders the real screens to PNG on a desktop JVM, for checking layouts without a phone.

## Fixes and access (0.4.1)
- Ending a trip stops the camera and detector; the results sit on the cartoon street, never the camera.
- The close button needs a press and release, then asks "End this trip?" with Keep playing first.
- Screen readers (TalkBack) can find and press every drawn button and read the scores, garage and badges (`A11y.java`).
- When the phone's "Remove animations" setting is on, the game drops pulses, confetti, wobbles and traffic motion.
- Sounds only play once they have finished loading.
- (0.4.2) If car spotting fails, only the session it failed in stops; a failure left over from before a pause is ignored, and the game offers Try again, the demo or Back.
- (0.4.3) Ten simple colours a child can name: silver and grey are one colour, Grey, and off-whites count as White. Silver cars already in a garage count as Grey.
- (0.4.4) White is judged against the light of the whole scene, so dull or dusty white cars under grey skies count as White. In bright light the old white level stays, so grey cars don't pass as white (`ColourClassifier.sceneLight`, `whiteCut`).
- (0.5.4) Colour survey: a separate test app, RR Colour Survey (`AndroidManifest-survey.xml`, built beside the game), that shows the game's own camera picture and colour read. Freeze a frame, tap a car, pick its real colour. It keeps the numbers, a 160 px picture of the frame and a 64 px picture of each car (shrunk by averaging, so plates can't be read), and shares them as one zip only when you press Send. The game itself is unchanged and still saves no pictures.
- (0.5.5) Survey after Dot's CP12 review: no pictures saved at all (the frozen frame stays in memory, the window is kept out of screenshots), body colours kept as a colour-and-count table, no clock time or device details, random ids. Silver can be labelled apart from Grey (it still plays as Grey). Each record adds the detector's own score, a light kind, camera settings and the app's read in the 8 frames before. Relabelling a car replaces its record, saves run off the main thread and the file is checked after each save. Send shows what's in the file first. Records from 0.5.4 are upgraded and its pictures deleted.
- (0.5.6) Survey after Dot's CP13 review: the upgrade also empties the outbox (old 0.5.4 zips could hold pictures) and reports anything it can't delete; nothing is saved, sent or deleted until the saved cars are read; each save is checked before and after it lands, and the count follows the file after any failure; Delete all says if anything was left. The trail, failure count and retry question start fresh after Home, resume or unfreeze. Storage is tested on a computer (SurveyStoreTest).
- (0.5.7) Survey after Dot's CP14 pass: if the car finder stops and the picture is unfrozen before the question shows, frames now carry on instead of stopping quietly (RR-027). Old pictures and outbox zips are deleted before the records are read, so a bad records file can't keep them. A folder that can't be listed counts as an error, never as empty. Lines that couldn't be read are reported.
- (0.5.8) Survey as a right-or-wrong check: tap a car on the live picture and the app freezes on it and says what colour it thinks. Tap Right, or the real colour if it's wrong, and it goes straight back to the camera. Other takes a short name for odd colours (letters only, 30 at most), and counts as neither right nor wrong. The top bar keeps a running score; each record says whether it came from Right or a pick. Tapping away from a car still freezes the whole picture to label several cars.
- (0.5.9) Weather for each run: the survey asks once when it opens (sunny, cloudy, rain, dusk, night, car park) and keeps it with every car, so the colour rules can be tuned per condition. The top bar shows it and can change it.
- (0.5.10) After Dot's CP17 review: the question names the app's main read only, with "Yes, Grey" (and "Yes, Silver" beside a Grey read), so a Yes never saves an alternate the tester didn't mean (RR-028). Colour reads no longer show over cars on the live picture; every 8th tapped car is blind, so the tester picks before seeing the guess. While a car's answer is saving, its buttons wait (RR-029). Not sure flashes "Saved, unscored".
- (0.5.11) Close calls count, from Byron's first 50 Sydney cars: a colour that gets at least three quarters of the winning colour's votes is offered too, in any light, and a car that keeps offering it can be caught as it (a blue-grey Mazda as Blue or Grey, a dark grey as Grey or Black). On those 50 cars, 34 were read right and 43 are now catchable as the colour Byron saw. The sun rules are unchanged until there is sunny data.
- (CI) RR-019: the check that no native library needs a newer Android than the app now reads the ELF note itself (tools/elf_android_api.py, with 17 tests on made-up files) and fails on a missing, cut, short or conflicting note, instead of parsing readelf text.
- (0.5.3) Review fixes to the sun colours: the either-colour allowance now needs recent hard-sun frames and fades when the sun goes, blue cars stay Blue under cloud, a sun-washed blue car can still be caught as Blue, and the white cut moves smoothly with contrast.
- (0.5.2) Colours in hard sun: blue sky no longer turns grey cars Blue, deep shadows no longer make silver read White, and in hard sun a pale car the camera can't settle counts as White or Grey, whichever was asked for. Tested on sampled pixels from field photos (no photos kept).
- (0.5.1) Minimum Android 8.0 for the new car-spotting library (RR-017), and the target card in the top bar always clears the score and garage (RR-018).
- (0.5.0) Ready for Google Play: targets Android 16 (API 36), with the back button and back gesture handled the Android 16 way (`BackGesture`), and a Play bundle build (`build-bundle.sh`). Car spotting moves from TensorFlow Lite 2.16.1 to LiteRT 1.4.0, whose native code suits phones with 16 KB memory pages, as Play requires. LiteRT needs Android 8.0 (API 26) or newer, so that is now the minimum (was Android 7.0).

## Build
Run `./fetch-deps.sh` once (it downloads TensorFlow Lite and the detector model), then `./build.sh`, which builds without Gradle using aapt2, zipalign, apksigner (Debian/Ubuntu `android-sdk-build-tools`,
`android-sdk-platform-23`), JDK 11+, and D8 from Google's `r8.jar`. It runs the tests first.
Set `ANDROID_JAR` and `R8_JAR` if yours are elsewhere. Signed with the debug key in `keystore/` (password `android`),
so later builds install over this one. The version is set only in `AndroidManifest.xml`.

For Google Play, run `./build-bundle.sh` after `./build.sh`. It makes `build/RoadRage-<version>.aab` with Google's
[bundletool](https://github.com/google/bundletool) (Apache 2.0; set `BUNDLETOOL_JAR`). Every push to `main` is also built and
tested on GitHub (`.github/workflows/build.yml`), which keeps the APK and the unsigned bundle for 14 days.

## Signing
The debug key is made on first build and stays out of git (`keystore/` is ignored). The Play bundle comes out unsigned and is signed with a separate private upload key that is never kept in this repository.

## Licence
Apache License 2.0 (see `LICENSE` and `NOTICE`). The code is open so anyone can check what the app does with the camera: it has no internet permission and keeps no pictures.

## Third-party parts (all free, permissive)
- LiteRT 1.4.0 (TensorFlow Lite), Apache 2.0 (`libs/`, bundled in the APK; from Google Maven)
- EfficientDet-Lite1 detection model from the TensorFlow model garden, Apache 2.0 (`assets/`, bundled)
- R8/D8, BSD 3-clause (build tool only, not bundled)
