# UX decisions

What Jason approved about how Ralkalest looks and behaves for the person, newest first. The rule is in
[`.claude/rules/ux-changes.md`](../.claude/rules/ux-changes.md). Add an entry in the PR that builds the change, with:

- **Decision:** what was decided, in a line
- **Approved by:** who, when and how, in their words where possible
- **Context:** what prompted it
- **Turned down:** the other options, and why
- **Cost:** what we gave up
- **See:** issues and PRs

## January 1, 2027: "You and your AI" in settings

**Decision:** The group "Your AI" in settings gets a first line, "You and your AI". It opens a page with what the onboarding
asked: what Ralkalest is used for, and how to hear of a waiting tab. Both can be changed there, and count right away. Below
them, "Connect your AI" is the onboarding's step for Rouse Context. Everything else in settings stays.

**The rule behind it:** What's in the onboarding is in settings as well. Jason: "I had assumed anything in onboarding would be in
settings as well". So a new question in the onboarding gets its line here in the same PR.

**Approved by:** Jason, in session. "Yes", after seeing the pictures and the explanation: one line at the top of the "Your AI" group,
which shows both onboarding answers, to change them there, while everything else in settings stays. The pictures had the two
answers and not "Connect your AI", which follows from the rule. Then "Approve" on January 1, 2027, after seeing pictures of the
page as built, with "Connect your AI".

**Left out:** "A change takes effect right away." below the lines. It was in the pictures. Jason: "Do we even need this text? It
should be fairly obvious and the expectation of most users".

**How it behaves:**

- The questions and answers are in the onboarding's words. Someone who never answered sees "Not chosen yet".
- "Send a notification" asks Android if it has to. If that's refused, the answer is "Just show it in Ralkalest", as in the onboarding,
  with "Notifications are off" and "Open Android settings" below it. If they then turn them on there, it's a notification after all.
- For a tab that waits already, the notification goes or comes with the answer.
- If notifications were turned off in Android later, the page says "Notifications are off" where the answer would be.
- "Connect your AI" opens Rouse Context. Without it on the phone, or if it won't open, its page opens in an F-Droid app, or else on
  GitHub.
- The default browser, which the onboarding's last screen offers, has Chromium's own line in settings.

**Good to know:**

- "Rouse Context isn't on this phone yet" and "Opens Rouse Context" below "Connect your AI". Ralkalest can't tell whether an AI is
  connected there, so it doesn't say.
- GitHub's page opens wherever the phone opens links, which can be Ralkalest. The onboarding prefers another browser, since
  Ralkalest can't show a page before that's over.
- "Used for" has no effect yet once the onboarding is over. There, it only decides what the last screen offers. It never changes what
  the AI can reach.

**See:** [#9](https://github.com/Monkopedia/ralkalest/issues/9)
## January 1, 2027: No pop-up about the bottom toolbar

**Approved** by Jason in session on January 1, 2027: "Sure", to "can we never show Chromium's 'A new look' pop-up?"

Chromium's pop-up "A new look for easy access to your essentials", about its bottom toolbar, never shows. It came up over a page from the
second start on, until someone pressed "Got it" or "Switch back". The toolbar, its switch in settings and Chromium's other pop-ups at
the start stay.

## January 1, 2027: After the onboarding: names, questions and the dot

Six follow-ups to [the onboarding](#january-1-2027-onboarding-its-first-two-questions). **Approved by:** Jason, in session, each
answer quoted below.

### The button and the dialog name the AI

**Decision:** The notification's button says "Give back to Claude" only if the AI gave that name, and otherwise "Give back to
your AI". The dialog's title does the same: "Claude needs you", or "Your AI needs you".

**Approved by:** Asked whether the button should say "your AI" in place of "Claude": "Can we fill with name given by mcp client?"
The dialog's title wasn't named in the question, and follows from it.

**Where the name comes from:** Rouse Context introduces itself under its own name, whatever the person chose. If they let it share
the AI's name with Ralkalest, which is off by default, the name comes with each call. So until that's turned on, it says "your AI".
An MCP client that connects without Rouse Context gives its title or its name as it connects.

**What's done to it:** It's text from outside, so it's one line of at most 30 characters, without anything that can't be seen,
such as blanks that count as letters, or characters that turn the direction of the text. A name without a letter or digit that
shows counts as none. So does one with "Ralkalest" or "Rouse Context" in it, whatever the case, spacing, accents or punctuation, since
it could pass for the app's own words. A name from right to left doesn't turn the words around it. A name in lower case without spaces is made readable: "claude-code" becomes
"Claude Code", and "ai", "mcp" and "client" are left out, so "claude-ai" becomes "Claude". "Unknown (#2)", which is what Rouse
Context calls an AI that gave no name, counts as none.

**Cost:** An AI can call itself anything else, also the name of another one. "Ralkalest" spelled with look-alike letters of another
alphabet, such as Cyrillic ones, isn't caught. A name such as "chatgpt" becomes "Chatgpt".

### Chromium doesn't ask about notifications after "Just show it in Ralkalest"

**Decision:** Chromium's own question at startup, whether it may send notifications, doesn't come for someone who chose none.
Sites that want to send some still ask.

**Approved by:** "In its startup, yes, I think so".

**Not asked:** The question doesn't come during the onboarding either, before there's an answer. Someone who chose notifications and turned them off in Android later can still get the question, as before. So can someone
whose first start is by a link, before the onboarding.

**Asked, taken back, and never answered:** Whether Chromium may still ask at a download and when Incognito is opened. We told Jason
they could skip it, since it makes no difference in this version: Chromium has code for that, but it's switched off for everyone. If a
later version switches it on, those would stop as well for someone who chose none, since it's all one count, and then it's a
question for Jason again.

### The dot is there with a notification too

**Decision:** The dot on the tabs button shows while a tab waits, whether the person gets a notification or not.

**Approved by:** "Yes".

### Notifications turned off in Android later

**Decision:** The turn goes on, and the dot shows it. Before, the AI got an error and there was no turn. It now hears that the person
got no notification, so that it can tell them itself. That's the same if only the "Your turn" kind is turned off.

**Approved by:** "Sure", to showing the dot instead.

### The last screen uses the same words as settings

**Decision:** It says "Send a notification" or "Just show it in Ralkalest", and no longer "Notification" or "Only in Ralkalest".

**Approved by:** "This wording is ok".

### Chromium doesn't ask to be the default browser

**Decision:** Its own question, from the third start on, doesn't come any more. The last screen of the onboarding offers it, and
Chromium's settings still do.

**Approved by:** "Yes".

**Not decided:** The last screen offers it only after "All my browsing". After "Just AI control" nobody asks. Jason was asked and
hasn't answered that part.

**Not asked:** If the onboarding itself is
broken and we give up on it, Chromium's question comes as before.

**Cost:** Someone who skips it on the last screen isn't reminded.

**See:** [#9](https://github.com/Monkopedia/ralkalest/issues/9), and [the plan](plan.md#chromiums-first-run) on how Chromium's questions
are stopped

## January 1, 2027: Onboarding, its first two questions

**Decision:** A new person gets our own screens before the browser: a welcome, questions about how the browser should
behave, connecting Rouse Context, and a last screen with the answers, each of which can be changed there.

**Approved by:** Jason, in session. The questions are theirs: "first question is are you using ralkalest for just AI control
or for all browsing", "what access should AI have, full access, granted access (when you say so), or access to just tabs it
makes", "2 options of share my logins or keep ai tabs separate" and "if you want push notifications when a tab is waiting
on you". They saw the screens drawn, and answered a list with suggestions: "Otherwise yes to anything I didn't mention".
Those on the list for onboarding, all with a yes suggested:

- "Just AI control" skips the questions about tabs and logins.
- If the AI has its own logins, a tab handed to it stays signed in as the person, and the screen says so.
- Connecting Rouse Context is part of it.
- No answer is chosen in advance. Until there is one, "Continue" can't be used. Jason: "We need a disabled state for buttons
  then".
- The AI stays out of Incognito, even with "Every tab".
- It says "your AI", not "Claude".

**When:** once for everyone, also for who had Ralkalest before. Asked "Should people who already have Ralkalest see it once after
updating?", Jason said "Yes". Whether it should wait for the tab shelves was suggested with a yes, and Jason asked "Why wait?
Is there a reason?". The agent answered that there was no strong one and that it would finish the missing pieces for the next
phone build. So that part is Jason's question and the agent's announcement, not a literal yes.

**Built so far:** the welcome, what the browser is for, how to hear about a waiting tab, connecting, and the end.

- It comes up at a start from the home screen, before anything of the browser shows, until someone gets to the end of it.
- "Just show it in Ralkalest" sends no notification. A coral dot sits on the tabs button while a tab waits. The same goes for
  someone who turned Android's question down.
- The AI's tools work meanwhile. It hears that the person doesn't get a notification, so that it can tell them itself.

**Left out, because it would do nothing yet:** the questions about tabs and logins, opening on the AI's tabs, "You can change
the answers later" and "You can do that in Settings", which both need "You and your AI" in settings. That page is
there now, but Jason hasn't been asked about the two sentences. The light that moves as
the phone tilts is a separate step.

**Approved on January 1, 2027, after it was built:**

- A link, a notification or a shortcut opens what it's for at once, and the onboarding waits for the next normal start, also if it
  was already open. Someone who taps a link wants that page, and not two questions first. Asked about "A link opens right away,
  onboarding waits for the next normal start", Jason said "Ok".
- Stopping halfway leads back to the same question, with the answers so far. Jason: "yes".
- "Get Rouse Context" opens its page in an F-Droid app if the phone has one, and otherwise its latest release on GitHub. Asked
  about the GitHub page alone, Jason said "Can we target f-droid first, then fall back to GitHub?". A browser or Google Play
  doesn't count as an F-Droid app.
- The welcome no longer says "Two questions first, so it knows how to behave." Jason: "This feels like too much explaining, 2
  screens is not a lot of onboarding, can we just skip this?" The agent took that as the line, not the whole welcome, and told
  them so.
- If the onboarding itself is broken, the person still gets the browser. Jason: "Approve", to how it was built. If the app crashed or
  was stopped twice while the onboarding was in front, the next start opens the browser without it, and without a message. So a
  fault costs the person two crashes at most before they're in. After that it's tried again once a day, twice at most, and after
  an update, and each of those can crash once. Going home from the onboarding doesn't count, and doesn't clear the count either. If
  Android doesn't show it at all, the browser opens after three seconds.

**Not asked:** Turning notifications on in Android's settings after
refusing them goes on with "Send a notification" as the answer. On wide screens it's a column in the middle.

**Cost:** With "Just show it in Ralkalest" the AI's message only shows in the browser, so the person doesn't hear of it while
they're elsewhere.

**See:** [#9](https://github.com/Monkopedia/ralkalest/issues/9), and [the plan](plan.md#chromiums-first-run) on Chromium's own first run

## December 31, 2026: The light on the metal follows the phone's tilt

**Decision:** Where the metal theme is, its light moves as the phone tilts: in onboarding, the tab switcher and settings, and
not while browsing. At most 60 frames a second, off with battery saver or Android's "remove animations". It stops after 2
minutes without a touch, and the next touch starts it again.

**Approved by:** Jason, in session. First: "I'm worried about power/performance if tilting, but try it". After the
numbers from a trial on a Pixel: "yes we should have something where there is a "full experience" like onboarding, tabs,
and settings, and then browsing or long open pages we don't do it, also wondering if we should have a timeout just in case
where we stop after like 2 mins". That the 2 minutes count from the last touch, and that a touch starts it again: "Yes to
all". The 60 frames, battery saver and "remove animations" were part of the question, and they didn't object.

**Context:** An idea from the theme's drawings. In the trial it took about 0.3 W more than a still screen while it moved.

**Built so far:** onboarding and settings. The tab switcher of our own gets it once there is one.

**Changed on January 2, 2027:** Leaning 30 degrees to the side moves the light half a width of the screen. Until then it was a whole
width. Jason, from their phone: "Tilt is too sensitive". They didn't say by how much. Halving it was our choice.

**Changed again on January 2, 2027:** Leaning 30 degrees now moves it an eighth of a width, a quarter of what proof-a-18 did. Jason,
after trying that build: "Still too much movement". A quarter was our choice, and they haven't judged it yet.

**Not asked**, and for Jason to judge on the phone:

- It starts where the drawings have it, however the phone is held.
- Only leaning left or right moves it, not forward or back.
- When it stops, it stays where it is.
- Coming back to the screen counts as a touch.

**Cost:** The gravity sensor is on while such a screen is used, even if the phone is still.

**See:** [#9](https://github.com/Monkopedia/ralkalest/issues/9)

## December 31, 2026: Settings in our theme, with the person's AI on top

**Decision:** The browser's own settings get the aluminium theme: metal behind them, each group a plate, and our lettering
for the page's name. A group "Your AI" comes first, with the choice of app for the assistant button.

**Approved by:** Jason, in session. They said of the choice of app: "This should be in settings". They then saw settings
drawn, and answered "Yes" to "can I build them as in the picture I sent? A 'Your AI' group goes on top, with the choice
of AI for the assistant button. Chromium's own settings follow below, in our look".

**Context:** Settings looked like Chromium's, and had nothing about the AI.

**Built later:** "You and your AI", the other line of that group in the drawing, [on January 1](#january-1-2027-you-and-your-ai-in-settings).

**Cost:** Switches keep Android's own colours, which follow the wallpaper. The group on top isn't found by the search in
settings. A few pages, such as the one for the search engine, have lines that stay flat, on the metal behind them.

**See:** [#8](https://github.com/Monkopedia/ralkalest/issues/8)

## December 31, 2026: The button for Gemini opens the person's own AI app

**Decision:** The button in the bottom bar opens an app the person chooses, and carries that app's icon, in one colour if
the app offers that. The first tap asks which app: known AI apps that are installed come first, then "Another app" with
every app. After that a tap opens the app, and a long press asks again.

**Approved by:** Jason, in session. They asked for it: "we also need to make the Gemini icon swap to selected AI, also how
do we filter ai apps? Manual list?" The list and the icon: "Yes to all". The drawing, with the first tap and the long
press described: "Yes, that selector looks fine".

**Context:** The button opened Gemini, whatever AI the person uses.

"Ask Gemini" in the browser's menu does the same as the button: "should this also change to the AI you picked, like the
button does?" was answered "Yes probably". The picker is also to be in settings; keeping the long press as well: "I guess".

**No known AI app installed:** the button and the menu's line are hidden. Jason: "I think if none of the AI apps we know
are installed, we should just disable the button", then of the menu "Can't we just hide the menu item?", and of the
button "Hide, as if disabled".

**Turning it off:** the browser's own "Show Gemini in the toolbar", under Appearance, is gone. A switch in "Your AI" takes
its place. Jason: "You can disable it in current chrome and we want to support disabling", and of the two places in
settings, "keep it separate but remove the other setting".

**Not asked:** The switch says "Show in the toolbar". As in Chrome, it only takes the button out of the bar, and the menu's
line stays. With no known AI app, the switch is off and can't be used. Settings still offer every app then, and choosing
one brings the button and the line back. While they show and no app is chosen, the menu says "Choose an AI app". A note in
the picker, which was in the drawing, says that this is only the app the button opens, and that the AI that can use the
tabs is the one linked in Rouse Context.

**Cost:** The list of known apps is kept by hand, so a new one is under "Another app" until it's added.

**See:** [#8](https://github.com/Monkopedia/ralkalest/issues/8)

## December 31, 2026: Our name in the browser's texts

**Decision:** Where Chromium's texts call the browser "Chrome", "Google Chrome" or "Chromium", they say "Ralkalest".

**Approved by:** Jason, in session. They asked for it: "A bunch of places still say chrome". What keeps its name, and the
names of the files, were then put to them as below, and answered "Yes".

**Context:** Only the app's label and logos had been changed. Settings, menus, dialogs and the browser's own pages still
had the old names.

**What keeps its name:** credits ("The Chromium Authors", "the Chromium open source project"), Google's
terms, addresses such as `chrome://version`, and other products such as ChromeOS, the Chrome Web Store, Chrome
Enterprise and DevTools. Where Google itself recommends Chrome, that stays too. The files the browser makes for
screenshots and QR codes are named `ralkalest_screenshot_…` and `ralkalest_qrcode_…`.

**Turned down:** nothing.

**Cost:** Some texts describe Google services that this build doesn't have, and now do so under our name. The name is
swapped word for word, so a new Chromium can bring a sentence that reads oddly.

## December 31, 2026: A bar and a dialog while it's the person's turn

**Decision:** When the person comes to a tab that waits for them, a dialog titled "Your AI needs you" shows the AI's
message, with "OK" and "Hand back without doing it". While they're on that tab, a bar at the bottom says "Your turn",
opens the message again, and has a "Hand back" button. It's in the aluminium theme.

**Approved by:** Jason, in session. They asked for it: "For the instructions I think a dialog that shows when the tab is
opened" and "When a tab is in your queue from ai, we should have a snack bar at the bottom for showing that state and a
button for hand back control". They then saw it drawn, and answered "Yes to all" to a list with "Can I build the tab and
hand-back screens".

**Context:** The only way to hand a tab back was a button on the notification.

**Turned down:** showing the message anywhere else in the browser. Of the list of tabs that need the person, Jason said
"feels like it won't fit, we should hold it for the dialog".

**Asked after it was built:** The bar hides while the person types. After handing back, they stay on the page until the
tab shelves are built, though the drawing goes to the AI's shelf. The dialog comes back until it's answered. Jason, on
those three: "I think so".

**Cost:** Someone already on the tab gets the dialog over the page they're reading.

**See:** [#8](https://github.com/Monkopedia/ralkalest/issues/8)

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
