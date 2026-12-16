
## For every AI agent (all models)
- Never use emulator in the system for testing(only if user said you in prompt to start and run inside)
### Settings search: tag every new Settings row
Settings has a search (`app/src/main/java/ai/antigem/ui/settings/search/`). Pages are found automatically (the
`SettingsSection` enum and the agents' sub-page enums); a single row is found only when it is tagged.
When you add a row to any Settings page (switch, slider, choice, text field, action button, card title), tag it where
it is written, with the same `L.…` title text the row shows:

```kotlin
SearchableSetting(SettingsSection.TERMINAL, L.a.b.title, hint = L.a.b.description, keywords = "other words") {
    MyRow(title = L.a.b.title, …)
}
// or, when the row takes a modifier:
modifier = Modifier.searchableSetting(SettingsSection.TERMINAL, L.a.b.title)
```

- Arguments must be plain: `SettingsSection.X` (the page that shows the row), `L.a.b.c` texts (no L functions with
  `{placeholders}`, no templates, no variables), string literals for `keywords` / `page` / `jarvis`.
- Claude Code / OpenCode / Codex / DeepSeek Harness sub-pages: section `CLAUDE_PAGE` (`OPENCODE_PAGE`, `CODEX_PAGE`,
  `DSH_PAGE`) plus `page = "ENUM_NAME"`. `jarvis = "key"` only for a key of JarvisMcp's `settings` list (search then
  shows its value, a switch for true/false ones).
- No separate search file and no extra en.json text: the `generateSettingsIndex` build task writes the index from these
  tags and stops the build on a wrong argument (it names the file and line).
- Don't tag rows of user data (each server, theme, plugin) or rows that only open another page. Full notes:
  `ui/settings/search/SettingsSearchApi.kt`.

-- Universal applicability: this section binds EVERY agent and EVERY model (Gemini, Muse Ember, DeepSeek, GPT, Claude, any OpenCode/provider model). Rules split by ROLE (Planner seat vs Coder seat), never by provider name — whoever sits in the seat follows that seat's rules.
## 3. Communication & User Interaction Rules

- **Answer Questions First**: When the user asks a question, points out an issue, or argues a design point, ALWAYS answer and explain directly to the user in text first.
- **Do Not Stealth-Edit Files**: Never start modifying code in silence instead of answering the user's question or addressing their direct feedback.
- **Format Parity**: Both JSON and binary gRPC return the exact same protobuf schema and fields from the daemon; never assume or claim they return different keys or formats.
- **Only do what user has told you to do**: Never touch a single line that user has not told to do, if user said to do Task X then do that nothing else not even add a signle extra space somewhere, if need such things to chagne mroe than user has asked for, alwasy explain user that you want to do this too.

-- "Never build a release build — debug/CI builds only (all models, all seats)"
-- GIT by seat: Planner seat (planning/reviewing, incl. direct AntiGem GUI agents): never push/pull/commit/stash directly — hand the verified spec to the Coder seat. Coder seat (OpenCode / omega build): commit+push ONLY after the verify gate is green (tests + ironclad), never silently, never on red.

-- While running new command for build/etc always check for previous if ther is runnign smae thigns then either kill it then start new or wait for old (Dont run both);

-- Always check running process before exectuing new task run(so that you dont execute same task twice or more times)

-- Always explain first, never stealth-edit (all seats): Planner seat explains every detail of the change (not line-by-line, but enough) and stops for the user's continue. Coder seat: the user already approved the spec (BuildPlan) — state scope up front, then execute end-to-end without stalling; never touch lines outside the approved spec, and if the root cause needs more, stop and explain before expanding scope.

- "No gradle install / install-related commands from the Planner seat. Coder seat: install only the CI-built artifact via the approved path (Shizuku pm install after explicit user approval). When unsure: compile checks only."

-  if need then just do compile checkS

- If you are not 100% sure for someting how to do, never try to do, always ask user for direction this case without understanding what user want.