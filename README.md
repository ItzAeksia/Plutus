# Plutus

A subscription, bill and spending tracker for Android. It shows what's leaving before you're next paid and what's going out each month, and never asks for a bank login. No ads, no accounts, no internet access.

| Before payday | Contract dates | Themes |
| --- | --- | --- |
| ![Home screen](docs/home.png) | ![A bill with its contract dates](docs/contract.png) | ![Look page](docs/look.png) |

Plutus is named after the Greek god of wealth. The icon is the letter pi, the first in his name, built from two stacks of coins.

> Get the APK from [Releases](https://github.com/ItzAeksia/Plutus/releases).
>
> **Early version.** Plutus is being built in stages. This one covers subscriptions, bills, totals, paydays, reminders, receipts, shared costs and savings. A bank CSV reader, a calendar and backup come next.

## What it does now

**Subscriptions and bills**

- Name, amount, currency, category, payment method, notes and a link to where you cancel
- Suggests common UK services as you type. Names only, because prices go out of date
- Pause, cancel, restart or archive anything, with its history kept
- **Share a bill,** equally or by your own amount. Totals count your share, and "leaving before payday" counts what really leaves your account
- Filter the list, and sort it by next date, cost or name

**Paydays**

- Shows what's leaving before your next payday, and what's left after bills
- Add as many incomes as you like, from the same button as bills and subscriptions, each with its own dates. Pick which one starts a new period
- Amounts are only ever what you type in, and you can leave them blank
- Type your bank balance to correct what's left. It lasts until your next main payday
- Irregular pay works too: you enter each payday

**Reminders and deadlines**

- A reminder before each payment, the day before at 9am unless you change it. Anything can have its own days, or none
- **Free trials** get a loud alarm the day before they start charging, using your alarm volume
- **Contracts** show when you can upgrade, the last day to say you're leaving, and when they end. The number of days is up to you
- **Cards:** add when one runs out, and see everything that will stop working. Only a name and a date, never the number
- **Price changes** from a date, such as £12.99 from March, with a week's warning
- Paid, Snooze and Cancelled buttons on the notification
- The home screen lists trials, contracts and cards with a date coming up
- Checks whether your phone might hold reminders back, and has a test button

**Receipts and spending**

- Snap a receipt, choose a photo, or share one from another app. It's read on your phone
- The shop, date and total appear below the photo for you to check, with anything uncertain in yellow. Nothing saves until you say so
- Long receipts can be several photos, and you can type something in with no receipt at all
- Suggests the category you used for that shop last time, and warns if you seem to have added the same receipt already
- **Refunds,** for all or part of a receipt, counted on the day the money comes back
- Split a receipt across categories
- Return-by and warranty dates, with reminders
- Turn a receipt into a bill that repeats
- See this pay period beside the same number of days into the last one
- Spending is listed by month, with where it went, and comes off what's left before payday
- Photos are kept encrypted, or deleted once saved if you prefer

**Savings**

- Tick some subscriptions and bills to see what cancelling them would save, before payday, a month and a year. Nothing is cancelled
- What you've saved so far by cancelling

**Dates, for bills and pay alike**

- Weekly, fortnightly, every 4 weeks, monthly, quarterly, yearly, or any number of weeks, months or years
- Last working day, last day of the month, a weekday such as the last Friday, working days before the end, or twice a month
- Moves to the working day before or after a weekend or bank holiday, if you want. Knows the bank holidays in England and Wales, Scotland, and Northern Ireland
- Skip months, such as council tax paid over 10 months
- Move a single payment or payday, or change its amount, without touching the rest
- Handles short months: something due on the 31st moves to the last day, then goes back to the 31st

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
- Receipt photos are shrunk, stripped of where and when they were taken, and encrypted. The original stays wherever you chose it from.
- Your phone's own camera app takes the picture, so Plutus doesn't ask for the camera.
- It asks to show notifications, to set reminders again after a restart, and, for the free trial alarm, to use exact alarms. Names and amounts stay off the lock screen if your phone hides sensitive notifications.
- Nothing goes to cloud backup, and nothing is copied when you switch phones.

## Good to know

- **There's no backup yet.** Uninstalling Plutus or losing your phone loses your entries. A password-protected backup is planned.
- Cancelling something in Plutus only changes Plutus. You still need to cancel with the company.
- Ordinary reminders can be a little late, because Android bundles them to save battery. The free trial alarm is exact, if you allow it.
- Some phones, Samsung included, put apps to sleep if you don't open them often. **Settings > Reminders** says if yours might, and how to stop it.
- 30 days is a common length for upgrades and notice, but it varies, so check your contract.
- Something due on payday itself isn't counted as leaving before it.
- "Left after bills" becomes "Left to spend" once you add spending. It only knows about what you've added.
- "Saved by cancelling" stops counting a year after each thing was cancelled, so it doesn't grow forever.
- Plutus doesn't keep track of who has paid you back for a shared bill.
- **Check every receipt.** Creased, faded or blurry ones can be misread. It only looks for the shop, date and total, not each item.
- If you type in your balance, only spending you add afterwards comes off it.
- The download is about 54 MB, mostly the receipt reader. That's the price of reading them without the internet.
- Bank holidays are built in up to the end of 2028. After that, only weekends count until you update.
- A year counts as 52 weeks or 12 months, less any months you skip.

## Coming next

1. Finding subscriptions in a bank CSV, a calendar, a widget, fingerprint lock and backup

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

Receipts are read by [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) (Apache 2.0), run with [ONNX Runtime](https://github.com/microsoft/onnxruntime) (MIT).

Fonts: Bricolage Grotesque, Literata, Atkinson Hyperlegible and JetBrains Mono, under their own open licences in [`licences`](licences). Bank holiday dates are from [GOV.UK](https://www.gov.uk/bank-holidays).
