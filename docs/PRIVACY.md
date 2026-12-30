# Yantra — Privacy Policy

_Last updated: 30 December 2026_

## The short version

**Yantra collects nothing.** There is no Yantra account, no analytics, no advertising and no
tracking. Nothing you write is sent to us.

Your tasks, notes and drawings are plain Markdown files on your device. If you turn on sync, those
files are pushed to **a git repository you own** on GitHub, using access you granted, and the
traffic goes from your device to GitHub without passing through us.

## What is stored, and where

| What | Where it lives | Leaves the device? |
| --- | --- | --- |
| Tasks, lists, notes, events, sketches | Plain files in the app's private storage | Only to your own GitHub repository, if you turn on sync |
| Images you add to a page | Copied (downscaled, metadata removed) into your workspace beside the page | Only to your own repository, if you turn on sync |
| Focus sessions | A log file in your workspace | Only to your own repository, if you turn on sync |
| Your GitHub access token | App-private storage, encrypted with a key held in the Android Keystore | Only to GitHub, to authenticate your own sync |
| Theme, accent, task order, chosen calendars, zoom | App-private preferences | No (see *Pairing a laptop* for theme and accent) |
| A diagnostics log | A file in the app's own storage | No |

Your access token and your workspaces are excluded from Android's cloud backup and device-to-device
transfer.

## Shared workspaces

A workspace can be a repository you share with other people on GitHub. What you write there is seen
by the people who have access to that repository — that is what sharing it means — and by nobody
else. Yantra does not publish anything, and there is no public feed.

- **Who added a task.** A task you add in a shared workspace records your GitHub username on its
  line (`by:yourname`), so the people you share with can see who wrote it. Your personal workspace
  never records it.
- **Inviting a collaborator.** If you invite someone to a workspace, Yantra asks GitHub to invite
  their username to that repository. The invitation, and everything after it, is between you, them
  and GitHub.

## Pairing a laptop

You can open your workspaces in Yantra on a laptop by scanning a QR code it shows.

- The QR code is read with Google Play services' code scanner, which runs on your phone and does not
  give Yantra access to the camera.
- The phone then sends the laptop a small parcel: your GitHub username, this device's name, the
  names and GitHub addresses of your workspaces, and your theme and accent. **It does not contain
  your access token** — the laptop signs in to GitHub on its own.
- The parcel is encrypted on the phone with a key only the laptop holds, and passed through a small
  relay because the two devices cannot reach each other directly. The relay cannot read it, and
  discards it after three minutes or once the laptop has collected it.

## Yantra on the web

The website (batunii.github.io/yantra) describes the app and lets you open your workspaces in a
browser. It is served by GitHub Pages, so GitHub handles the request as it does for any website.
The site has no cookies, no analytics and no third-party scripts.

- When you sign in on a laptop, the browser gets **its own** GitHub sign-in, kept in that browser's
  storage on that computer. It is renewed every few hours and goes only to GitHub.
- Your list of workspaces, theme and a running focus timer are kept in the same browser storage.
- Your tasks are read from and written to your repository directly, browser to GitHub.
- **Sign out** removes the sign-in from that browser. Clearing the site's data removes everything.

## The diagnostics log

To help fix problems, Yantra keeps a short log on your device of what the app did: which screens
were opened, when syncs ran and whether they worked, and counts of changes. It holds **no task
content** — no titles, notes or drawings — only identifiers, counts, outcomes and GitHub's own error
messages. It stays on your device.

## Your calendars

If you turn on **Show my calendars**, Yantra reads events from the calendars you choose, so it can
draw them beside your tasks.

- Yantra **only ever reads** your calendars. It never adds, changes or deletes an event.
- What it reads is used to draw the screen and is not stored or sent anywhere.
- Which calendars you picked is remembered on that device only, never written to your repository.
- You can revoke access at any time in Android's **Settings › Apps › Yantra › Permissions**.

When you link a task to a meeting, Yantra writes a line in **your** workspace holding the meeting's
identifier, a cached title and a time, so the link survives and something still shows if the
calendar cannot be read. If that workspace syncs, that line goes to your repository like any other.

## GitHub

Sync is optional and off until you set it up.

- Yantra signs in through GitHub's own device sign-in, or with a personal access token you paste
  yourself. We never see your GitHub password.
- The token is used only to read and write the repositories you chose.
- You can disconnect a workspace, or sign out entirely, in **Settings › GitHub**. Signing out
  discards the token from this device.
- To revoke Yantra's access permanently, remove it in your GitHub account under
  **Settings › Applications**.

## Deleting your data

There is no account to delete, because you never made one with us.

- Uninstalling the app removes every local file and the stored token.
- Your repository is yours: delete it on GitHub, or keep it and stop using the app.
- Signing out in the app removes the token from the device.

## Notifications

Reminders and the focus timer are scheduled locally by your device. Nothing is sent through a push
server, and no notification content leaves your phone.

## Children

Yantra is a task app with no public social features, no advertising and no data collection. It is
not directed at children.

## Changes

If this policy changes, the updated version will be published here and the date above will change.

## Contact

Questions about this policy: <sai@napkin.ie>
