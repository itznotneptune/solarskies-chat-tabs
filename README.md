# SolarSkies Chat Tabs

Staff mod for SolarSkies that sorts chat into separate windows and tabs. Client-side Fabric add-on for
[Chat Patches](https://modrinth.com/mod/chatpatches); not affiliated with or endorsed by the Chat Patches project.

- Several chat windows on screen, each with its own tabs. Move, resize, stack and hide them.
- Include and exclude filters per tab, as plain text or regex. A regex can't freeze the game.
- Keep a tab's messages out of the main chat.
- Export and import windows and tabs, to share a layout with other staff.
- Built-in staff preset: **Import / Export** → **Add staff tabs** adds ready-made SolarSkies staff windows and tabs.

## Versions
Each Minecraft version has its own branch:

| Branch | Minecraft | Fabric API | Java |
|---|---|---|---|
| `1.21.11` (default) | 1.21.11 | 0.141.6+1.21.11 or newer | 21 or newer |
| `26.2` | 26.2 | 0.161.0+26.2 or newer | 25 or newer |

Both need Fabric Loader 0.19.5 or newer and Chat Patches **8.0.0** for the same Minecraft version, with its own
dependencies (YACL). Mod Menu is optional. This is the `1.21.11` branch.

## Install
Put the jar in your `mods` folder, next to Fabric API, Chat Patches and YACL. Remove Chat Patches Extended if you have
it: this mod replaces it, and the game won't start with both. Your windows and tabs are copied over on the first start.
Old export files still import; move them from `config/cpextended-exports/` to `config/solarskies-chat-tabs-exports/`.

## Updates
When the game starts, and every hour on the hour, the mod asks GitHub for this repository's newest release. If there's a newer version for your
Minecraft version, it downloads that jar into the same `mods` folder and checks it against the checksum GitHub publishes.
When you close the game, the old jar is deleted, and the next start uses the new version. Until then, a popup and a chat message only you
see remind you every hour. Turn this off with **Settings** →
**Update automatically**. Nothing about you or your settings is sent.

## Settings menu
Bind **Open configuration** under Options → Controls → Key Binds → SolarSkies Chat Tabs (unbound by default), use Mod
Menu, or right-click a chat window and choose **Window settings...**.

- **General**: the global hiding switch and the list of windows.
- **Settings**: updates, and the opacity, text size and line spacing of chat windows.
- **A window**: its on/off and visible switches, and its tabs. Add, edit, move or delete tabs here.
- **A tab**: its name, switches and filters. Click **Save** to apply them. Filters apply to new messages only.
- **Import / Export**: share or back up everything, one window or one tab. Importing only adds; it never changes what you have.

## Using windows in game
- **With chat closed**, windows show their newest lines, fading like the vanilla chat. They're hidden by F1, by Chat Visibility: Hidden, when disabled, and when you hide them.
- **With chat open** (the chat input box stays focused):
  - **Click a tab** to select it; selecting it clears its unread count.
  - **Drag the strip background** to move a window; **drag the bottom-right grip** to resize it. Edges snap to the screen, the chat input bar, the main chat and other windows; hold **Shift** to place it freely. Positions are saved.
  - **Scroll** with the mouse wheel or the scrollbar. Each window scrolls independently.
  - **Drag a tab** onto another window's tab strip to move it there. Drop it on empty space to put it in a new window. Dropping on the chat input, on Chat Patches' controls or on another window's body cancels, and so does Esc.
  - When tabs don't fit, use the strip's **arrows** or the wheel over the strip. An arrow turns gold if a tab scrolled out of view has unread messages, and red if one is suspended.
  - **Right-click a window** for its menu: **Bring to front**, **Send to back**, **Reset size** (the size a new window gets; the position is kept), **Mark all as read**, **Hide window**, **Show hidden windows** (when any are hidden) and **Window settings...**. Right-clicking a tab also offers **Tab settings...**. Click outside the menu to close it.
- Clicking a window brings it to the front. Clicks on the chat input, Chat Patches' search field, buttons and context menu always go to them, never to a window.

## Hiding messages safely
Turning on **Hide from main chat** for a tab keeps matching messages out of the main chat; you read them in that tab.
- **A message is hidden only when it's safe.** All of these must hold:
  - at least one enabled, working tab in an enabled window with "Hide from main chat" receives it;
  - the global **Hiding** switch (main settings screen) is on.

  Otherwise it stays in the main chat:
  - messages that only disabled or suspended tabs, or tabs in disabled windows, would receive;
  - Chat Patches' world-join boundary lines;
  - a message that replaces a duplicate already visible in the main chat;
  - restored messages whose format can't be recognized reliably;
  - every message while the mod reports a compatibility problem with Chat Patches (the settings then show **Hiding: Paused**).
- **Hidden messages are kept for this session only**, in their tabs, up to Chat Patches' chat history limit (`chatMaxMessages`, 16,384 by default). When the limit is exceeded, the oldest hidden messages are dropped from the tabs. Leaving a world with Chat Patches' "vanilla clearing" on, or clearing the chat (F3+D), also clears them.
- **Chat Patches' chat log is not a guaranteed backup.** Chat Patches still logs hidden messages and restores what its log holds when you start the game again. Its log has its own limit, and this mod doesn't rely on it.
- **Turning hiding off, disabling a tab or window, or moving a tab never loses hidden messages.** They stay in their tab.
- **Deleting a tab** that holds hidden messages no other tab holds asks first. Those messages go back into the main chat in their original order.
  - If that would push the main chat over its limit, the confirmation says how many **older visible messages will be pruned**; they may not be recoverable.
  - If even one of the hidden messages couldn't survive (it's older than everything the main chat keeps), the deletion is **refused** and nothing changes. You can keep, disable or move the tab instead.
  - Deletions are also refused while the chat is open, loading or restoring, or while Chat Patches' history limit can't be read.

## Restored history
When you join a world after starting the game, Chat Patches restores its saved chat. Tabs with **Restored history** on receive the restored messages that match their filters:
- Chat Patches' timestamp and duplicate counter are ignored for matching.
- The message text, including saved name formatting, is matched as it was saved.
- Messages in an unrecognized format still go to matching tabs but are never hidden.
- **Restored messages are routed by the tabs as they are now.** A message that stayed visible in the main chat when it first arrived (for example while hiding was off, or before a tab existed) can be hidden after a restart, when a tab with **Restored history** and **Hide from main chat** matches it. The reverse also happens: a message hidden last session comes back visible if no hiding tab restores it. Chat Patches' log is the only source; the mod never saved which messages were hidden.

## Search
Chat Patches' search field (in the chat screen) also filters every window, each in its own tab history.
- Plain search uses Chat Patches' settings (case sensitivity, "show full chat when nothing matches"). A tab with no matches says "No matches".
- In **regex mode**, the mod shows only Chat Patches' own results. Its results don't include hidden messages or messages that arrived after the search, so a window may say **"Partial results"**. An invalid expression shows **"Invalid search expression"** and the full history.
- Search never changes routing, hiding, history or unread counts.

## Settings file, backups and recovery
- **Files:**
  - `config/solarskies-chat-tabs.json`: the settings in use. It's safe to edit by hand; the game detects edits by content.
  - `config/solarskies-chat-tabs.json.bak`: the **last-good backup**, your settings as they were **before the most recent change saved in game**. Each successful save moves the version it replaces into `.bak`, byte for byte (hand edits and unknown entries included).
  - `config/solarskies-chat-tabs.json.corrupt-<time>`: a copy of a file that couldn't be read.
- **When the backup is updated:** only when the version being replaced is valid and is the one the game loaded or saved (or a hand edit it already applied). A broken file, a file from a newer version, or an outside edit the game hasn't applied never becomes the backup; the older backup is kept instead. There's no backup before your first saved change, and none if you only ever edited the file by hand.
- If the file **can't be used** (broken, or from a newer version), saving is disabled and the settings run read-only (from a valid backup if there is one). The settings screen offers, each after confirmation:
  - **Restore from backup**: writes `.bak` back as `solarskies-chat-tabs.json` and uses it. The backup is checked first; if it's missing, damaged or from a newer version, the button is unavailable and says why. Deleting tabs through a restore follows the same hidden-message rules as deleting them by hand (confirmation, or refusal).
  - **Replace file**: writes the settings currently in use as `solarskies-chat-tabs.json`.
- **What the backup doesn't cover:** it's one generation old and contains settings only (never messages). After a crash or failure at the wrong moment it may be one generation older than expected, and a power loss or file-system fault can undo a recent save. It's a recovery aid, not a guarantee.
- If the file was **changed outside the game** in a way that can't be applied, saving is blocked until you choose **Apply file** or **Overwrite file**.
- Messages are never written to this file. Only settings are.
- **Known limitation:** if another program writes the file in the fraction of a millisecond between the mod's last check and its save, that external change is overwritten.

## Known limitations
- **Matching is text only.** Players are recognized only by how their name appears in the message. Rank prefixes, nicknames and custom chat formats change that text. Translated server messages match in your client's language.
- **Chat Heads:** the matched text of player messages includes Chat Heads' head placeholder (for example `<[Steve head]SteveSteve> …`), so a filter like `<Steve>` doesn't match. Filter on the message content or `Steve>` instead.
- **Chat Patches custom name format:** restored messages keep the custom name format (for example `[Steve]`). Filters written for `<Steve>` don't match them.
- **Mods that keep their own reference** to the main chat's message list may not see messages moved back by a tab deletion.
- **A tab suspended after an error** stays suspended until you restart the game.
- **Chat Patches 8.0.0's own log** stops saving new messages once it's at its limit and the message count no longer changes. That's Chat Patches' behavior.

## Building
`./gradlew build` with JDK 25. The jar is in `build/libs/`.

## License
The code is [LGPL-3.0-only](LICENSE): you may read, change and share it, and changed versions you share must stay under
the same license with their source available. The bundled RE2/J library's license is in `THIRD_PARTY_NOTICES.txt`.

The SolarSkies name, logo and rocket artwork belong to SolarSkies and aren't covered by that license. Replace them if
you publish your own version.
