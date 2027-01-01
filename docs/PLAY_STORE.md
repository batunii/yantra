# Publishing Yantra on Google Play

What the Play Console asks for, and what to answer. RELEASE.md covers the signing key and CI; this
covers the store. Package: `ie.shoonya.yantra`.

## 1. The build to upload

Play takes an **Android App Bundle**, not an APK. CI builds one on every signed run:

- Push a tag `vX.Y.Z` → the GitHub Release carries `yantra-vX.Y.Z.aab` beside the APKs.
- Any signed branch build → the run's artifacts include `yantra-bundle-<sha>`.

`versionCode` in `app/build.gradle.kts` must go up for every upload, and Play remembers every one it
has seen — including ones uploaded to a test track and never released.

## 2. Decide before the first upload (cannot be undone)

**Play App Signing.** Play re-signs what it distributes. Choose at enrolment:

- **(a) Google generates the app signing key**, and `yantra-release.jks` becomes the *upload key*.
  Simplest. But everyone who sideloaded an APK from GitHub has an app signed by our key, and Play's
  copy will be signed by Google's — Android refuses to update one with the other. Those people would
  uninstall and reinstall (their workspaces return on sync; anything never synced is lost).
- **(b) Use the existing key as the app signing key** ("Export and upload a key from Java
  keystore", using Google's PEPK tool), then create a new upload key. Sideloaded installs then
  update from Play in place. Recommended if anyone besides us has installed it.

Either way, keep the `.jks` backup (`scripts/stage-key-backup.sh`).

**Testing requirement.** A *personal* developer account created after November 2023 must run a
closed test with at least 12 testers opted in for 14 continuous days before it can apply for
Production. The Console dashboard says whether this applies. If it does: Testing → Closed testing →
create a track, add testers by email or a Google Group, upload the bundle there first.

## 3. Store listing

| Field | Value |
| --- | --- |
| App name | Yantra |
| Short description (≤80) | Tasks, calendar and focus timer — plain Markdown files in a GitHub repo you own. |
| Category | Productivity |
| Contact email | sai@napkin.ie |
| Privacy policy | https://batunii.github.io/yantra/privacy/ (built from `docs/PRIVACY.md`; live once `main` deploys) |
| App icon (512×512) | `docs/play/icon-512.png` |
| Feature graphic (1024×500) | `docs/play/feature-1024x500.png` |
| Phone screenshots (2–8) | To take on the phone — see below |

The icon and feature graphic are the shipped Cobalt Day launcher icon — `ic_launcher_bg_cobalt.xml`
and `ic_launcher_fg_day.xml`, the visible middle 72 units of the 108 canvas — rendered by the two
HTML files beside them (headless Chrome, `--window-size` = the image size). Not
`design_handoff_app_icon/icons/*.svg`, which predate the square-cornered, thinner gate, and not
`YANTRA-icon.png` at the repo root, which is the old sun-and-tick icon. If the launcher icon
changes, re-render these from the drawables.

**Full description** (≤4000):

> Yantra — yet another notes, to-dos and reminders app — is a task list, a calendar and a focus
> timer that keeps everything as plain Markdown files.
>
> • Lists and smart lists — Today, overdue, #labels, priorities, anything you can describe.
> • One order everywhere: by priority, then date, or exactly as you wrote it.
> • A calendar that puts your tasks beside your meetings, and lets you set time aside for a task.
> • A focus timer with a live notification, and stats on where your time went.
> • Pages for notes, pictures and hand-drawn sketches under any task.
> • Widgets for a list, for today, and for your calendar.
>
> Your data is yours. Yantra has no account and no server. Everything lives on your phone, and if
> you turn on sync it goes to a GitHub repository you own — readable by any editor, diffable,
> and still there if you stop using the app. Share a workspace with someone by sharing the repo.
>
> No ads. No tracking. No analytics.

**Screenshots** — light theme, real-looking but not personal data: Home, a list sorted by priority,
Today, the week calendar, a running focus session, a page with a sketch. 1080×2340 from the phone
is fine (Play wants a 16:9–9:16 ratio and 320–3840 px sides).

## 4. App content (Policy → App content)

- **Privacy policy**: the URL above.
- **App access**: all functionality is available without special access. Note for reviewers:
  "Works fully offline. Sync is optional and uses the reviewer's own GitHub account."
- **Ads**: No.
- **Content rating** (IARC questionnaire): Utility/Productivity. No violence, sexuality, gambling or
  user-to-user chat; shared workspaces are only with GitHub collaborators the user invites.
- **Target audience**: 18+ (or 13+). Not designed for children.
- **News / Health / Financial / Government apps**: No.
- **Foreground service** (`FOREGROUND_SERVICE_SPECIAL_USE`): paste the justification from
  RELEASE.md, and give a link to a short unlisted video: start a focus session → leave the app →
  the notification and lock-screen controls keep counting → pause / stop from the notification.
- **Exact alarms**: see §6.

## 5. Data safety

Google counts data sent off the device even to the user's own storage, so answer conservatively:

| Question | Answer |
| --- | --- |
| Does the app collect or share user data? | Yes (app content goes to the user's GitHub when sync is on) |
| Is all collected data encrypted in transit? | Yes |
| Can users request deletion? | Yes — sign out / uninstall; the repository is the user's to delete |
| Account creation | The app does not let users create an account |

Data types, each **Collected · not shared · optional · purpose: App functionality**:

- *Files and docs* and *Other user-generated content* — tasks, notes, sketches (when sync is on).
- *Photos* — only pictures the user adds to a page (when sync is on).
- *Calendar events* — only when a task is linked to a meeting (id, title, time written to the repo).
- *User IDs* — the GitHub username, in shared workspaces (`by:`) and in the encrypted laptop-pairing
  parcel (ephemeral, end-to-end encrypted).

Also check Google's data disclosure for the ML Kit / Play services code scanner (used for laptop
pairing) and add what it lists.

## 6. Exact alarms (decided)

The app declares `SCHEDULE_EXACT_ALARM`, not `USE_EXACT_ALARM`. Play allows `USE_EXACT_ALARM` only
for alarm-clock and calendar apps; `SCHEDULE_EXACT_ALARM` needs no declaration form.

- From Android 14 the grant starts off. The first time someone sets a reminder, Yantra says why and
  opens the system's "Alarms & reminders" page, once. After that the ask is a quiet note in
  Settings › Notifications.
- Without the grant a reminder still fires, within ten minutes (`ReminderScheduler`'s window).
- Granting or revoking it re-arms every reminder (`BootReceiver`).
