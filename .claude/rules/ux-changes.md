# UX changes need Jason's approval first

Anything that changes what the person sees or how the app behaves for them needs explicit approval **before
implementation starts**, and an entry in [`docs/ux-decisions.md`](../../docs/ux-decisions.md) in the same PR.
Adapted from Rouse Context's rule of the same name.

An issue with options and a recommendation is context, not approval. Neither is a design talk in which Jason
hasn't said to go ahead. Approval is their own reply, in session.

## Needs approval and a log entry

- Onboarding: the questions, their order, wording and defaults
- The tab switcher and its shelves: what's on each, and how a tab moves between them
- What the AI can reach, and how the person grants or takes back access
- Whether the AI shares the person's logins
- The hand-over: how a tab waiting on the person shows up, its message, and giving it back
- Notifications and permission prompts: which ones, and when
- Anything that switches the tab or brings the browser forward while the person is using the phone
- The theme, and the look of any new screen
- Adding, removing or changing parts of Chromium's own interface, such as the Gemini button
- Where an error shows up for the person, and how they recover from it

## Doesn't need approval

- Fixes that bring back behavior that was approved or clearly intended
- Changes only the AI notices, such as tool results, as long as they don't widen what it can reach
- Docs that describe what the app already does
- Tests and build work

If a bug has two or more reasonable fixes that differ for the person, choosing between them is a UX decision. If
unsure, ask.

## How to ask

1. Ask first whether Jason already has a plan.
2. If not, or if they ask for ideas, give the options with their trade-offs. For anything visual, show a picture.
3. Wait for a clear yes. A question that's still open isn't one.
4. Then build it, and add the log entry with what was approved, when, and in Jason's words where possible.
