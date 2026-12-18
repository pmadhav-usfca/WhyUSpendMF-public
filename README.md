# WhyUSpendMF

**A private, phone-only budgeting app for Android in the style of Monarch Money.** Your cards, bank accounts,
401(k), HSA and brokerage sync through **your own free Plaid account**, straight to your phone. There's no server,
no sign-up and no ads, and your financial data never leaves the device.

**[⬇ Download the latest APK](../../releases/latest)** · Android 11 or newer

<table>
  <tr>
    <td align="center" valign="top"><img src="docs/screenshots/home.png" width="200" alt="Daily spending calendar, upcoming bills, accounts"><br><b>Home</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/activity.png" width="200" alt="Transactions with color-coded categories"><br><b>Activity</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/budget.png" width="200" alt="Flex budget with rollover"><br><b>Budget</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/invest.png" width="200" alt="Daily gains and losses per account and position"><br><b>Invest</b></td>
  </tr>
</table>

*All screenshots show demo data.*

## Contents

1. [Features](#features)
2. [How your data is kept private](#how-your-data-is-kept-private)
3. [Setup, step by step](#setup-step-by-step)
   1. [Install the app](#1-install-the-app)
   2. [Get your free Plaid keys](#2-get-your-free-plaid-keys)
   3. [Enter the keys in the app](#3-enter-the-keys-in-the-app)
   4. [Try it with test banks (Sandbox)](#4-try-it-with-test-banks-sandbox)
   5. [Connect your real accounts (Trial)](#5-connect-your-real-accounts-trial)
   6. [Make it yours](#6-make-it-yours)
   7. [Back up, move phones and update](#7-back-up-move-phones-and-update)
4. [Troubleshooting](#troubleshooting)
5. [More screens](#more-screens)
6. [Build it yourself](#build-it-yourself)

## Features

| | What's there |
| --- | --- |
| **Home** | A GitHub-style **daily spending calendar** for the month (darker = more spent; switch months, tap a day to see what you bought, choose categories to leave out such as rent), bills coming up, accounts grouped by type with a color badge each, card utilization and due dates |
| **Activity** | Every transaction with color-coded categories. Search plus filters (date range, amount, account, category, tag). Rename a merchant, recategorize, add tags or notes, exclude from budget, or turn an edit into a rule |
| **Budget** | Flex budgeting (income − fixed − non-monthly = what you can spend) or per-category budgets, month by month, with **rollover** so unspent money carries into next month |
| **Invest** | **Daily gains and losses** for the portfolio, each account and each stock or fund (shares × price move, so deposits don't count), a 30-day bar chart to pick the day, top gainers and losers; holdings, allocation, gain vs. cost basis, and **performance over 1M / 90D / YTD / 1Y** |
| **Which card should I use?** | Pick dining, groceries, travel, rent and so on, and see which of your cards earns the most. Shows rewards you missed in the last 90 days. Presets for popular cards, every rate editable |
| **Card offers** | Which card has a deal where (Chase Offers, Amex Offers, Capital One Offers…). Banks don't share these through Plaid, so add them by hand or take a screenshot of your bank's offers page: the app reads it on the phone (bundled ML Kit text recognition, nothing uploaded). Matching offers show on a purchase |
| **Rules** | Auto-categorize by merchant, account or amount; rename merchants; add tags; exclude from budget |
| **Categories & tags** | Create your own categories (Education, Kids' sports…), give any category a color, and total spending by tag (#work, #trip) |
| **Recurring & alerts** | Bills, subscriptions and paychecks detected automatically; alerts for card due dates, low balances and large charges |
| **Goals & reports** | Savings goals with the monthly amount needed; cash flow, savings rate, spending by category and by tag |
| **Accounts** | Give any card or account a nickname and color; the nickname is used everywhere else in the app |
| **Widget** | Home-screen widget with this month's spending vs. budget and your top categories (amounts can be hidden) |
| **Look** | Light, dark or follow-the-system theme (Settings); dark purple tab bar |
| **Security** | Fingerprint or screen-lock to open, encrypted database, screenshots blocked, encrypted backups |

## How your data is kept private

- **Phone ↔ Plaid only.** The app talks directly to Plaid's API with your own keys. There's no WhyUSpendMF server
  in between, and the developer never sees your keys or your data.
- **Encrypted at rest.** Everything is stored in a SQLCipher (AES-256) database whose key is protected by the
  Android Keystore.
- **Locked.** The app opens with your fingerprint or screen lock and blocks screenshots and the recent-apps preview.
- **Encrypted backups.** Exports are AES-256-GCM encrypted with a passphrase you choose, and they're never sent anywhere
  unless you move the file yourself.
- **No tracking.** The app has no analytics, ads or crash reporting of its own.

## Setup, step by step

Plan on about 15 minutes, plus however long Plaid takes to approve your free Trial (usually minutes).

### 1. Install the app

1. On your Android phone, open the **[latest release](../../releases/latest)** and tap **WhyUSpendMF.apk**.
2. When asked, allow your browser to **install unknown apps**. If Play Protect warns about an unknown developer,
   tap **More details → Install anyway** (this happens with any app installed from outside the Play Store).
3. Open the app and unlock it with your fingerprint or screen lock.

<img src="docs/screenshots/locked.png" width="200" alt="Lock screen">

### 2. Get your free Plaid keys

Plaid is the service banks use to share data with apps like Monarch and Venmo. You bring your own Plaid account,
which keeps you in control and costs nothing on the Trial plan.

1. **Sign up** at [dashboard.plaid.com](https://dashboard.plaid.com/signin) and verify your email. Free Trial plans
   are available to new Plaid teams (US/Canada only) created on or after April 15, 2026.
2. **Allow the app's package name.** Go to **Developers → API** ([direct link](https://dashboard.plaid.com/developers/api);
   newer dashboards call it **Build → API**). Next to **Allowed Android package names**, click **Configure**, then
   **Add New Android Package Name**, enter:

   ```
   com.whyuspendmf.app
   ```

   and click **Save Changes**. Without this, connecting fails with
   *"INVALID_FIELD: Android package name must be configured in the developer dashboard"*.
3. **Copy your keys.** Under **Developers → Keys**, copy your **client_id** and your **Sandbox secret**.
4. **Apply for the Trial plan** with the button on the Dashboard homepage, or at
   [dashboard.plaid.com/trial-plan](https://dashboard.plaid.com/trial-plan). Finish any identity-verification step it
   shows. Most applications are approved right away; flagged ones can take a few business days, and Plaid emails you.
   Once approved, a **Production secret** appears under **Developers → Keys**.

**What the Trial plan gives you:** real bank data for free, including Transactions, Balance, Liabilities and
Investments, for up to **10 Production connections (Items)**. After 10 you'd have to upgrade to a paid plan, and
removing a connection does **not** give its slot back, so connect each login once, carefully (step 5).

### 3. Enter the keys in the app

**More → Settings & backup → Plaid keys:** paste your **client_id** and **Sandbox secret** (add the
**Production secret** later, once your Trial is approved), tap **Save keys**, and leave **Environment** on **Sandbox**.
The keys are stored only in the app's encrypted database on your phone.

<img src="docs/screenshots/settings.png" width="200" alt="Settings with Plaid keys, alerts, widget and backup">

### 4. Try it with test banks (Sandbox)

You can do this while your Trial application is pending. Sandbox uses fake banks and doesn't use any of your 10 slots.

1. **More → Connections → Add a card or bank account**, pick any bank, and sign in with
   **`user_good`** / **`pass_good`**.
2. Explore: transactions, budget, investments and alerts all fill in with test data.
3. When you're done, **remove the Sandbox connections** before switching to Production.

### 5. Connect your real accounts (Trial)

1. In **Settings → Plaid keys**, paste your **Production secret**, tap **Save keys**, and set **Environment** to
   **Production (Trial)**.
2. In **More → Connections**, connect each bank login **once**:
   - **Add a card or bank account** for checking, savings and credit cards (transactions, balances and card bills).
   - **Add a 401(k), HSA or brokerage** for investment accounts (holdings and performance).
3. On Plaid's account screen, **tick every account** you want from that login. Several accounts at one bank (a card plus
   checking, say) use just **one** slot.

<img src="docs/screenshots/connections.png" width="200" alt="Connections: Trial slots used and connected logins">

Good to know:

- **History:** the first sync asks Plaid for up to **24 months** of transactions. How far back you actually get
  depends on the bank. Investment performance and balance history start from your first sync and fill in daily.
- **Linked a brokerage, 401(k) or HSA as a bank by mistake?** Don't remove it (that wastes a slot). Tap
  **Add investments** on that connection: Plaid reopens for the same login, you allow investments and tick the
  investment accounts. It's the same connection, so **no new slot is used**.
- **A bank needs you to sign in again?** Tap **Reconnect** on it. That also reuses the same slot.
- The app syncs in the background. Tap ⟳ to sync now.

### 6. Make it yours

- **Budget:** pick Flex or Category budgeting, set amounts, and turn on rollover for things like Travel.
- **Categories & tags:** create your own, recolor any category, and hide the ones you don't use.
- **Accounts:** tap an account in **More → Accounts** to give it a nickname and color, or add manual accounts (a car, cash).
- **Card offers:** **More → Card offers → Read a screenshot**, pick the card, then pick a screenshot of the offers page in your bank's app. Untick anything misread and save.
- **Spending calendar:** tap **Change** under the calendar on Home to choose which categories it leaves out (rent is left out at first).
- **Theme:** **More → Settings & backup → Theme**: light, dark or system.
- **Which card should I use?** Match each card to a preset and set its point value once.
- **Rules:** tap a transaction, pick a category and tick **Always use this category for…**, or tap
  **Create a rule from this…** to match by amount or account.
- **Widget:** long-press your home screen → **Widgets → WhyUSpendMF → Monthly spending**.

<table>
  <tr>
    <td align="center" valign="top"><img src="docs/screenshots/categories.png" width="200" alt="Categories with colors"><br><b>Categories & tags</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/cards.png" width="200" alt="Best card per category"><br><b>Which card should I use?</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/rules.png" width="200" alt="Rules"><br><b>Rules</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/widget.png" width="200" alt="Home-screen widget"><br><b>Widget</b></td>
  </tr>
</table>

### 7. Back up, move phones and update

- **Back up:** **More → Settings & backup → Export backup**, choose a passphrase, and save the file somewhere safe
  (Google Drive, say). The backup includes your Plaid keys and your connections, so restoring it never re-links a bank
  or uses a Trial slot.
- **New phone:** install the app, then **Import backup** → passphrase → pick the file → **Restore**.
- **Updating:** install the newer APK from [Releases](../../releases) over the old one; your data stays.
  If Android says **"App not installed"**, that build was signed with a different key. Export a backup, uninstall,
  install the new APK, then import the backup.

## Troubleshooting

| Problem | Fix |
| --- | --- |
| *INVALID_FIELD: Android package name must be configured…* | Add `com.whyuspendmf.app` under **Allowed Android package names** (step 2.2) |
| *INVALID_API_KEYS* | Re-copy the client_id and secret from **Developers → Keys**. **Production (Trial)** needs the Production secret saved |
| Trial still pending | Check the Dashboard for an unfinished identity-verification step and your email (including spam). Use Sandbox meanwhile |
| A bank shows "needs sign-in" | **Connections → Reconnect** (no new slot) |
| Linked an investment account as a bank | **Connections → Add investments** on that login (no new slot) |
| Used all 10 Trial slots | Removing connections won't free slots. Upgrade the Plaid plan, or keep the 10 you have |
| "App not installed" when updating | Different signing key: Export backup → uninstall → install → Import backup |
| Fewer months of history than expected | That bank shares less through Plaid; nothing in the app changes it |

## More screens

<table>
  <tr>
    <td align="center" valign="top"><img src="docs/screenshots/more.png" width="200" alt="Menu"><br><b>More</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/accounts.png" width="200" alt="Accounts"><br><b>Accounts</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/activity-filter.png" width="200" alt="Search filters"><br><b>Search filters</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/reports.png" width="200" alt="Reports"><br><b>Reports</b></td>
  </tr>
  <tr>
    <td align="center" valign="top"><img src="docs/screenshots/recurring.png" width="200" alt="Recurring bills and income"><br><b>Recurring</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/goals.png" width="200" alt="Goals"><br><b>Goals</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/alerts.png" width="200" alt="Alerts"><br><b>Alerts</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/offers.png" width="200" alt="Card offers by store"><br><b>Card offers</b></td>
  </tr>
  <tr>
    <td align="center" valign="top"><img src="docs/screenshots/account-edit.png" width="200" alt="Nickname and color for an account"><br><b>Nickname & color</b></td>
    <td align="center" valign="top"><img src="docs/screenshots/home-dark.png" width="200" alt="Home in dark theme"><br><b>Dark theme</b></td>
    <td></td>
    <td></td>
  </tr>
</table>

## Build it yourself

Requirements: JDK 17 and the Android SDK (platform 36), or just Android Studio.

```bash
git clone https://github.com/pmadhav-usfca/WhyUSpendMF-public.git
cd WhyUSpendMF-public
./gradlew assembleRelease        # app/build/outputs/apk/release/
```

Without a signing key the build uses your machine's debug key. To sign with your own key, set `WUSMF_KEYSTORE`
(path to a .jks), `WUSMF_KEYSTORE_PASSWORD`, `WUSMF_KEY_ALIAS` and `WUSMF_KEY_PASSWORD` before building. Keep using
the same key: Android only installs an update over an app signed with the same key. If you change the
`applicationId`, allow that package name in your Plaid Dashboard instead.

```
app/src/main/java/com/whyuspendmf/app/
  core/    budgets, rules, recurring detection, card rewards and offers, daily gains/losses, spending calendar,
           investment performance, colors (plain Kotlin)
  data/    encrypted database, Plaid API, sync, backups, alerts
  ui/      Jetpack Compose screens
  widget/  home-screen widget (Glance)
```

---

*WhyUSpendMF isn't affiliated with Plaid, Monarch Money or any bank or card issuer. Card reward presets are a
starting point; check your card's current terms. Nothing here is financial advice.*
