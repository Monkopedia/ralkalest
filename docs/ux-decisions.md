# UX decisions

What Jason approved about how Ralkalest looks and behaves for the person, newest first. The rule is in
[`.claude/rules/ux-changes.md`](../.claude/rules/ux-changes.md). Add an entry in the PR that builds the change, with:

- **Decision:** what was decided, in a line
- **Approved by:** who, when and how, in their words where possible
- **Context:** what prompted it
- **Turned down:** the other options, and why
- **Cost:** what we gave up
- **See:** issues and PRs

## December 31, 2026: Our name in the browser's texts

**Decision:** Where Chromium's texts call the browser "Chrome", "Google Chrome" or "Chromium", they say "Ralkalest".

**Approved by:** Jason, in session: "A bunch of places still say chrome".

**Context:** Only the app's label and logos had been changed. Settings, menus, dialogs and the browser's own pages still
had the old names.

**Not asked:** what keeps its name. That's credits ("The Chromium Authors", "the Chromium open source project"), Google's
terms, addresses such as `chrome://version`, and other products such as ChromeOS, the Chrome Web Store, Chrome
Enterprise and DevTools.

**Turned down:** nothing.

**Cost:** Some texts describe Google services that this build doesn't have, and now do so under our name. The name is
swapped word for word, so a new Chromium can bring a sentence that reads oddly.

## December 31, 2026: Our icon inside the app too

**Decision:** Ralkalest's icon replaces Chromium's logo in the app's own screens and on the browser's own pages, such as
`chrome://version`. Small one-colour logos become the icon's one-colour version, and "chromium" next to the logo becomes
"Ralkalest".

**Approved by:** Jason, in session. The question was "Replace the smaller Chromium logos inside the app with your icon?",
with a yes suggested before a release on F-Droid. The answer to it and others on the list: "Otherwise yes to anything I
didn't mention". The question didn't mention the browser's own pages. The lettering of the name (Sora, semi-bold) was
asked separately, with a picture and "built-in pages like `chrome://version`" named: "Yes".

**Context:** The launcher icon had been replaced, but the logo was still in the app. It's Google's trademark.

**Turned down:** leaving them.

**Cost:** They're found by their shape and by fingerprint, so a new Chromium that draws them anew stops the build until
they're looked at. Texts still say "Chromium" in places, and the logo is still in the pictures of the
developer tools and in one of the browser's web page drawings.

**See:** [#9](https://github.com/Monkopedia/ralkalest/issues/9)

## December 31, 2026: Claude follows its links into new tabs

**Decision:** When a link Claude clicked opens a new tab, Claude moves to that tab and can use it.

**Approved by:** Jason, in session. The question was "May Claude follow a link it clicked into the new tab it opens? In
rare cases it could land in a tab you open from its page at the same moment", with a yes suggested. The answer to it and
others on the list: "Otherwise yes to anything I didn't mention".

**Context:** The new tab opened, but Claude stayed on the old page and couldn't see it.

**Turned down:** leaving Claude in the tab it was in.

**Cost:** Chromium doesn't say who opened a tab. One that the person opens from Claude's page while Claude's click is
still being dealt with looks the same, so Claude could end up in it. That's a moment as a rule, and up to some ten
seconds on a slow page.

**See:** [#3](https://github.com/Monkopedia/ralkalest/issues/3), [#11](https://github.com/Monkopedia/ralkalest/pull/11)

## December 30, 2026: The app icon

**Decision:** The launcher icon is a brushed aluminium disc in three sections with curved seams, around an off-centre
hole with a teal rim. Its background is dark brushed metal, and there's a one-colour version for Android's themed icons.

**Approved by:** Jason, in session, on drawings: "1 with the hole is good, go with that for now".

**Context:** The app still had Chromium's own icon. Jason wants to be able to release on F-Droid, and that icon is
Google's trademark.

**Turned down:** the Chromium logo etched in aluminium, which Jason liked, because of the trademark; a knob, a coin, an
ingot from four angles, a bar cut in two, an offset bore, an eclipse, and shutters with five blades, with a solid teal
centre, or with the hole further out.

**Cost:** The seams are faint at home screen size. Chromium's logo is still in a few places inside the app.

**See:** [#9](https://github.com/Monkopedia/ralkalest/issues/9)

## December 30, 2026: UX changes need approval

**Decision:** Ralkalest uses UX approvals like Rouse Context's.

**Approved by:** Jason, in session: "I want to adopt ux approvals like rouse context so I have control".

**In the app before this rule**, and so never approved: the "Your turn" notification with its "Give back to Claude"
action, and Chromium's own interface as F-Droid ships it, in English only. These stay until they're redesigned.

**Being designed, not approved yet** ([#8](https://github.com/Monkopedia/ralkalest/issues/8),
[#9](https://github.com/Monkopedia/ralkalest/issues/9)): onboarding, the tab switcher with shelves, messages on
waiting tabs, the theme, and which assistant the toolbar button opens.
