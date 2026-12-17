# Google Play Console answers for Road Rage 0.5.0

Drafted answers for the Play Console forms. Nothing here has been submitted; the account owner fills in and submits each form.

## App details
- **App name:** Road Rage
- **Default language:** English (Australia)
- **App or game:** Game. **Category:** Casual.
- **Free or paid:** Free.
- **Publisher:** Wu Works Pty Ltd (organisation account).
- **Privacy policy URL:** https://github.com/beroccaboy/road-rage/blob/main/docs/privacy-policy.md

## App access
- All features are available without a login or special access. The game needs the camera; with no camera permission it shows a screen asking for it.

## Ads
- **Contains ads:** No.

## Content rating (IARC questionnaire)
- **Category:** Game.
- **Violence:** No. Cars are "caught" with a cartoon bracket and star. Nothing is damaged, hurt or blown up.
- **Fear, sexuality, bad language, drugs, alcohol, tobacco:** No.
- **Gambling or simulated gambling:** No. Golden cars are found by spotting, with no wagering, loot boxes or purchases.
- **Users can interact or exchange content:** No.
- **Shares the user's location:** No.
- **Digital purchases:** No.
- **Expected result:** the lowest age rating in each region (for example PEGI 3, ESRB Everyone, Australia G).

## Target audience and content
- **Target ages:** 6 to 8, 9 to 12. (Adults can play too, but the game is designed for children.)
- Because children are a target audience, the Families policy applies:
  - No ads, no analytics, no third-party SDKs that collect data. The only native library is LiteRT (TensorFlow Lite), which runs the car model on the phone and sends nothing.
  - The camera picture is used only on the phone, held in memory and dropped. Nothing is saved or sent.
  - The app has no INTERNET permission, so it cannot send anything.
- **Appeals to children unintentionally:** not applicable, it is aimed at children.
- **Teacher Approved:** optional, not applied for.

## Data safety
- **Does the app collect or share any of the required user data types?** No.
  - Camera frames are processed only on the device and never leave it, so they are not "collected" under Play's definition.
  - Game progress (cars caught, badges, best score) is stored only on the phone and never sent.
- **Is all user data encrypted in transit?** Not applicable, no data is sent.
- **Can users request that data is deleted?** Not applicable, nothing is collected. Uninstalling removes local progress.
- **Independent security review:** No.

## Permissions declared
- `android.permission.CAMERA`, used while playing to spot cars. No other permissions.

## Other declarations
- **Government app:** No. **Financial features:** None. **Health features:** None. **News app:** No.
- **Target API level:** 36 (Android 16). **16 KB page size:** supported (LiteRT 1.4.0 native libraries are 16 KB aligned; checked in CI).

## Store listing
- Short and full description: see store-listing.md.
- Icon 512 x 512, feature graphic 1024 x 500, five 1920 x 1080 screenshots: see docs/store-art/.
