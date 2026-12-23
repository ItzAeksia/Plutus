# Plutus

A subscription and bill tracker for Android. It shows what's going out each month, and never asks for a bank login. No ads, no accounts, no internet access.

| This month | Two currencies | Themes |
| --- | --- | --- |
| ![Home screen](docs/home.png) | ![A light theme with two currencies](docs/home-light.png) | ![Theme settings](docs/settings.png) |

Plutus is named after the Greek god of wealth. The icon is the letter pi, the first in his name, built from two stacks of coins.

> Get the APK from [Releases](https://github.com/ItzAeksia/Plutus/releases).
>
> **Early version.** Plutus is being built in stages. This one covers subscriptions, bills and totals. Paydays, reminders and receipts come next.

## What it does now

**Subscriptions and bills**

- Name, amount, currency, category, payment method, notes and a link to where you cancel
- Suggests common UK services as you type. Names only, because prices go out of date
- Weekly, fortnightly, every 4 weeks, monthly, quarterly, yearly, or any number of weeks, months or years
- Handles short months: something due on the 31st moves to the last day, then goes back to the 31st
- Pause, cancel, restart or archive anything, with its history kept
- Filter the list, and sort it by next date, cost or name

**Totals**

- What's going out this month, and how much of it is still to leave
- An average month and a full year, split by category
- Each currency has its own totals. Plutus never converts between them

**Looks**

- Sixteen themes shared with [Ogma](https://github.com/ItzAeksia/Ogma), eight dark (Night, AMOLED, Phoenix, Poseidon, Hades, Artemis, Odin, Dionysus) and eight light (Light, Sepia, Persephone, Iris, Apollo, Athena, Aphrodite, Boreas)
- One theme for day and one for night, following your phone, or a single theme all the time
- Four fonts, including Atkinson Hyperlegible, and adjustable text size

## Privacy

- Plutus doesn't have Android's internet permission, so it can't send your data anywhere. You can check this in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml). Links you add open in your browser.
- Your entries are kept in an encrypted database (SQLCipher). Its key is locked by your phone's own key store and can't leave the phone.
- Nothing goes to cloud backup, and nothing is copied when you switch phones.

## Good to know

- **There's no backup yet.** Uninstalling Plutus or losing your phone loses your entries. A password-protected backup is planned.
- Cancelling something in Plutus only changes Plutus. You still need to cancel with the company.
- Changing an amount changes it for earlier payments this month too, until dated price changes arrive.
- A year counts as 52 weeks or 12 months.

## Coming next

1. Pay schedules, and what's leaving before you're paid
2. Reminders, free trials, contract end dates, expiring cards and price changes
3. Receipts read from a photo on the phone, and one-off spending
4. Shared costs, money saved, and "what if I cancelled these?"
5. Finding subscriptions in a bank CSV, a calendar, a widget, fingerprint lock and backup

## Build it yourself

You need JDK 17 and the Android SDK (platform 36).

```
./gradlew assembleDebug        # the app
./gradlew testDebugUnitTest    # tests, with screenshots in app/build/screens
```

`connectedDebugAndroidTest` tries the whole app on a phone or emulator, with its real encryption.

On GitHub, the **Build** workflow only runs when it's started by hand. Publishing a release needs four secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.

## Credits and licence

Made by [ItzAeksia](https://github.com/ItzAeksia). Free software under the [GNU GPL, version 3 or later](LICENSE).

Fonts: Bricolage Grotesque, Literata, Atkinson Hyperlegible and JetBrains Mono, under their own open licences in [`licences`](licences). Bank holiday dates are from [GOV.UK](https://www.gov.uk/bank-holidays).
