# Helix Keymap (T68k) for IntelliJ IDEA

[![IntelliJ Platform](https://img.shields.io/badge/IntelliJ%20Platform-2025.1+-000000.svg?logo=intellij-idea&logoColor=white)](https://plugins.jetbrains.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF.svg?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![JDK](https://img.shields.io/badge/Java-21+-ED8B00.svg?logo=openjdk&logoColor=white)](https://openjdk.org)
[![Helix](https://img.shields.io/badge/Modal-Helix-03C7D3.svg)](https://helix-editor.com)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

A modal editing plugin for JetBrains IDEs implementing the [Helix](https://helix-editor.com) editor's **selection-first
paradigm**, deeply integrated with IntelliJ's native IDE intelligence, AST capabilities, and refactoring engines.

The goal of this plugin is to provide a complete and polished Helix-like experience directly within JetBrains IDEs,
combining the authentic Helix selection-first workflow with native IntelliJ IDEA capabilities.

- **Plugin ID**: `jp.titze.helix`
- **Vendor**: [Thorsten Titze](https://github.com/Toshi68k)
- **Target IDE**: IntelliJ IDEA 2025.1+ (Community & Ultimate) and JetBrains IDEs

> [!WARNING]
> **Beta Notice**: I have been using this plugin daily for real work for several months; however, it is still considered
> **beta** software and might contain bugs or incorrect behavior. Feedback and issue reports are warmly welcomed on 
> [GitHub Issues](https://github.com/Toshi68k/t68k-intellij-helix/issues), but please don't flood me with AI slop!

---

## Key Features

- **Selection-First Paradigm**: In Helix, motions first create active selections, and actions operate directly on those
 selections.
- **Native Multi-Caret**: All motions and actions natively operate across all active carets simultaneously using
  IntelliJ's `CaretModel` and `SelectionModel`.
- **Deep IDE Intelligence**: No bespoke reimplementations—all code navigation, symbol search, hover documentation,
  diagnostics, and refactoring directly invoke native IntelliJ actions via `ActionManager`.
- **Modal Editing with Visual Feedback**:
    - **Normal** (`NOR`): Block cursor, selection motions, action triggers.
    - **Insert** (`INS`): Standard bar cursor, raw typing delegated to IntelliJ.
    - **Select** (`SEL`): Block cursor, motions extend selections from anchor.
    - **Per-Mode Cursor Shapes**: Configurable caret shapes per mode (`block`, `bar`, `underline`, `hidden`) via Settings
      or `[editor.cursor-shape]`.
    - **Status Bar Widget**: Displays active mode in a color-coded pill (`NOR` in Indigo/Cyan, `INS` in Emerald
      Green, `SEL` in Purple/Magenta when `color-modes = true`), macro recording indicator (`[REC]`),
      multi-caret count (`3 sel`), active register (`reg: a`), and pending key chords (e.g., `NOR 3 sel reg: a 2 g-`).
      Clicking the widget opens the interactive Command Palette or Registers picker.
    - **Cursor Tinting**: Dynamically tints the editor cursor to match the active mode color (`cursor-tint = true`).
    - **Flash-on-Yank**: Instant, subtle Helix-themed visual feedback highlight across single and multiple carets when
      yanking selections.
- **Command Palette (`:`)**: Lightweight command prompt supporting standard Helix buffer commands (`:w`, `:q`,
  `:wq`, `:wa`, `:qa`, `:vsp`, `:sp`, `:format`, `:increment`, `:decrement`, `:toggle-helix`, `:config-open`,
  `:config-reload`, `:set-option`) and `Ctrl+r <reg>` register insertion.
- **Configurable Keymaps & Editor Options (`intellij.toml` / `config.toml`)**: Authentic Helix key rebinding and
  `[editor]` configuration via `~/.config/helix/intellij.toml` (or fallback `~/.config/helix/config.toml` / custom path).
  Dedicated `intellij.toml` protects your CLI Helix setup while supporting direct IntelliJ actions (`:action <ActionId>`),
  multi-command macros, live editor option overrides (`scrolloff`, `cursorline`, `rulers`, `line-number`, `color-modes`,
  `cursor-shape`, `search.smart-case`, `soft-wrap`, `whitespace`, etc.), and automatic live reload on save without 
  restarting the IDE.
- **Dynamic Which-Key Menus**: Which-Key hints automatically adapt to user keybindings and chord overlays in real time.

---

## Installation

### From JetBrains Marketplace
1. In your JetBrains IDE, open **Settings / Preferences** (`Cmd+,` on macOS, `Ctrl+Alt+S` on Windows/Linux).
2. Navigate to **Plugins** &rarr; **Marketplace**.
3. Search for **Helix Keymap (T68k)** and click **Install**.
4. Restart the IDE when prompted to complete the installation.

### Manual Installation (From Disk)
1. Download `t68k-intellij-helix-<version>.zip` from [GitHub Releases](https://github.com/Toshi68k/t68k-intellij-helix/releases).
2. Open **Settings / Preferences** &rarr; **Plugins**.
3. Click the gear icon (&gear;) &rarr; **Install Plugin from Disk...**.
4. Select the downloaded `.zip` archive.
5. Restart the IDE when prompted.

---

## Compatibility Note

Helix operates as a complete modal editing environment. Running **IdeaVim** concurrently creates severe key interception
conflicts. This plugin declares an incompatibility with IdeaVim (`<incompatible-with>IdeaVIM</incompatible-with>`). 

> **IMPORTANT**: Please disable or uninstall IdeaVim prior to enabling Helix Keymap.

---

## Editor Scope & Activation

By default, Helix is active in all primary code editors, diff viewers, and read-only viewers (including diff left/base panes and decompiled files). To prevent interference with terminal sessions or tool windows, activation scope is configurable under **Settings &rarr; Tools &rarr; Helix Keymap**:

- **Code Editors**: Active (locked, core functionality).
- **Diff & Merge Viewers**: Active by default.
- **Read-Only Viewers & Diff Left/Base Panes**: Active by default (navigation, selection, and yanking work normally; Insert mode and edits remain blocked with a `"Buffer is read-only"` notice). Opt-out via settings.
- **Terminal Tool Windows**: Always excluded (raw terminal keys pass through untouched).
- **Console / REPL Editors**: Inactive by default (opt-in via settings).
- **VCS Commit Message Editors**: Inactive by default (opt-in via settings).
- **Other Editors**: Inactive by default (opt-in via settings).

You can also toggle Helix globally on or off at any time by executing `:toggle-helix` in the Command Palette (`:`) or
invoking the action `Helix: Toggle Helix Mode`. When Helix is toggled off, the status bar widget displays `OFF`.

---

## Tool Windows Navigation (Experimental)

Helix Keymap provides modal keyboard navigation for trees, lists, and tables inside IntelliJ tool windows, eliminating
the need to reach for arrow keys once you open the Project explorer, VCS log, or Find results.

> [!NOTE]
> **Disabled by default**: To preserve IntelliJ's traditional type-to-search muscle memory, this feature is marked
> **Experimental** and must be explicitly enabled under 
> **Settings &rarr; Tools &rarr; Helix Keymap &rarr; General & Scope**.

### Key Translations

| Helix Key           | Native Action     | Tree Behavior                                                      | List / Table Behavior                          |
|---------------------|-------------------|--------------------------------------------------------------------|------------------------------------------------|
| `j` / `k`           | `↓` / `↑`         | Move down / up one row                                             | Move down / up one row                         |
| `h`                 | `←`               | Collapse node or jump to parent                                    | Swallow (pass-through)                         |
| `l`                 | `→`               | Expand node or jump to first child                                 | Swallow (pass-through)                         |
| `gg`                | `Home`            | Jump to first row                                                  | Jump to first row                              |
| `ge`                | `End`             | Jump to last row                                                   | Jump to last row                               |
| `Ctrl-d` / `Ctrl-u` | Page half down/up | Scroll half page down / up                                         | Scroll half page down / up                     |
| `Ctrl-f` / `Ctrl-b` | PageDown / PageUp | Scroll full page down / up                                         | Scroll full page down / up                     |
| `o` / `Enter`       | `Enter`           | Open or execute default action                                     | Open or execute default action                 |
| `[count]`           | Repeat            | Multiplies navigation (e.g. `5j`, `12k`)                           | Multiplies navigation                          |
| `/` / `?`           | Speed Search      | Open native speed search (forward / backward)                      | Open speed search (forward / backward)         |
| `n` / `N`           | Next / Prev match | Next / prev match (respects `/` vs `?`)                            | Next / prev match (respects `/` vs `?`)        |
| `Space`             | Tool window menu  | Open Which-Key tool window switcher (also configurable for Commit) | Open Which-Key tool window switcher            |
| `Ctrl+w h/j/k/l`    | Window focus jump | Focus adjacent tool window or return to editor (shows Which-Key)   | Focus adjacent tool window or return to editor |
| `Ctrl+w w`          | Return to editor  | Return focus to the active editor (shown in `Ctrl+w` Which-Key)    | Return focus to the active editor              |
| `Esc`               | Native Esc        | Returns focus to the active editor                                 | Returns focus to the active editor             |

### VCS Commit Tool Window (`Alt+0`)

| Helix Key | Target / Action  | Behavior                                                                                                         |
|-----------|------------------|------------------------------------------------------------------------------------------------------------------|
| `s`       | Stage / Toggle   | Toggle checkbox in Changelist mode, or stage (`Git.Stage.Add`) / unstage (`Git.Stage.Reset`) in Git Staging mode |
| `Space`   | Switcher / Stage | Opens the Tool Window Switcher by default; toggleable in settings to stage / toggle checkboxes instead           |
| `d`       | Diff preview     | Open diff preview (`Diff.ShowDiff`) for the selected change (also active in `Version Control`)                   |
| `e`       | Edit in editor   | Open the selected file in an editor and focus it (`EditSource`, like `Cmd+Down`/`F4`; also in `Version Control`) |
| `c`       | Commit message   | Focus the commit message box cleanly for typing                                                                  |

### Safety Guards & Fail-Open Design
- **Text Inputs & Inline Editing**: Text fields (such as VCS filter inputs, Find query bars, commit message editors, 
  and inline file renames) automatically bypass modal navigation and accept raw typing.
- **Speed Search Active**: While speed search is open, all typing passes through natively for query entry. By default,
  the first `Enter` confirms the search (closes speed search without executing the item, preserving the match for `n`/`N`
  or inspection), and a second `Enter` (or `o`) opens/runs the selected item. Disable **Confirm speed search on Enter
  without executing** in settings if you prefer native single-`Enter` execution.
- **Tool Window Switcher (`Space` / `Space+W`) & Focus Menu (`Ctrl+w`)**: Pressing `Space` in an eligible tool window (or `Space+W` / `:tool-windows` from an editor) opens a dynamic, installation-aware Which-Key menu listing tool windows available in the active project (e.g., `e` Project, `g` VCS, `c` Commit, `D` Problems, `f` Find, `s` Structure, `S` Services, `r` Run, `d` Debug, `b` Build, `G` Gradle, `t` Terminal, `B` Database, `m` Maven, `M` Bookmarks, `T` TODO, plus any installed plugin tool windows) or returning to the editor (`w` / `Space` when in a tool window). To launch it from the **Terminal** tool window without conflicting with shell shortcuts, bind any key to **Helix: Open Tool Window Switcher** (`jp.titze.intellij.helix.toolWindowSwitcher`) under **Settings → Keymap**; Helix intercepts that binding inside Terminal before PTY shortcut overrides. In `Commit`, **Also open switcher menu on Space in Commit tool window** is enabled by default (`s` always stages/toggles); uncheck it to use `Space` directly for staging/checkboxes in `Commit`. Non-`Commit` checkbox trees keep native `Space`. `Ctrl+w` also displays a compact Which-Key menu (`h`/`j`/`k`/`l`/`w`).
- **Dialogs & Popups**: General dialogs and popups pass through natively.
- **Configurable Targets & Safe Boundary Crossing**: Enable or disable per target window (Project, Find/Usages, VCS,
  Problems, Structure, Services/Run, Debugger, Other) and toggle seamless `Ctrl+w` boundary jumping. Boundary jumps only
  target enabled, Helix-navigable tool windows (with trees, tables, or lists) — skipping `Terminal` and text-only
  consoles so `Ctrl+w` never strands focus.

---

## Ctrl Key Handling & Platform Policies

Helix relies on several `Ctrl` chords for navigation (`Ctrl-d`, `Ctrl-u`, `Ctrl-f`, `Ctrl-b`, `Ctrl-o`, `Ctrl-i`, `Ctrl-s`, `Ctrl-c`). To balance Helix modal navigation with native operating system and IDE conventions, the plugin implements platform-aware routing:

- **macOS**: All `Ctrl` chords default to **Helix** in both Normal and Insert modes.
- **Windows & Linux**:
  - **Normal Mode**: `Ctrl-c` (toggle line comment), `Ctrl-s` (save jump to jumplist), and standard Helix motions 
    (`Ctrl-d`, `Ctrl-u`, `Ctrl-f`, `Ctrl-b`, `Ctrl-o`, `Ctrl-i`, `Ctrl-w`) are routed to **Helix**.
  - **Insert Mode**: Shortcuts default to the **IDE** so typing in Insert mode preserves native conventions (such as 
    `Ctrl-c` copy, `Ctrl-v` paste, `Ctrl-s` save file, `Ctrl-a` select all).
- **Customizable**: You can customize ownership for built-in `Ctrl` chords individually in both Normal and Insert modes
  under **Settings &rarr; Tools &rarr; Helix Keymap &rarr; Ctrl Keys**, and bind any custom `C-*` key or multi-stroke
  `Ctrl` chord (including `C-j`, `C-k`, `C-/`, `C-S-*`, or `"no_op"`) in `intellij.toml` / `config.toml` or **Keybindings**
  settings. Explicit **IDE** overrides in **Ctrl Keys** always route to the IDE; otherwise, custom `C-*` bindings take
  precedence over built-in Helix defaults in Normal, Select, and Insert modes while uncustomized Windows/Linux Insert
  defaults continue routing to the IDE.

---

## Helix Keymap Reference

### Motions (Create / Extend Selections)

| Key                                      | Description                                                                                                                          |
|------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------|
| `[count]<motion>`                        | Repeat motion N times (e.g. `5j`, `3x`, `2w`, `2fa`, `100gg`, `15g\|`)                                                               |
| `f<char>`                                | Move to next occurrence of `<char>` (inclusive, searches across lines)                                                               |
| `t<char>`                                | Move till next occurrence of `<char>` (exclusive, stops before `<char>`, supports `<Enter>`)                                         |
| `F<char>`                                | Move to previous occurrence of `<char>` (backward, inclusive)                                                                        |
| `T<char>`                                | Move till previous occurrence of `<char>` (backward, exclusive, stops after `<char>`)                                                |
| `Alt+.`                                  | Repeat last motion (`f`, `t`, `F`, `T`, `mm`, `[`/`]`) (`repeat_last_motion`)                                                        |
| `/`                                      | Search forward for regex pattern (`search`)                                                                                          |
| `?`                                      | Search backward for regex pattern (`rsearch`)                                                                                        |
| `n`                                      | Jump to next match (`search_next`; in Select mode extends carets `extend_search_next`)                                               |
| `N`                                      | Jump to previous match (`search_prev`; in Select mode extends carets `extend_search_prev`)                                           |
| `*`                                      | Search for selection or word under cursor with word boundaries (`search_selection`)                                                  |
| `Alt+*`                                  | Search for selection or word under cursor without word boundaries                                                                    |
| `w`                                      | Advance to the start of the next word                                                                                                |
| `b`                                      | Move backward to the start of the previous word                                                                                      |
| `e`                                      | Advance to the end of the current/next word                                                                                          |
| `W`                                      | Advance to the start of the next WORD (non-whitespace chunk)                                                                         |
| `B`                                      | Move backward to the start of the previous WORD                                                                                      |
| `E`                                      | Advance to the end of the current/next WORD                                                                                          |
| `ge`                                     | Move backward to the end of the previous word                                                                                        |
| `x`                                      | Select current line (including newline); pressing `x` again extends to the next line (`extend_line_below`)                           |
| `X`                                      | Extend selection to whole line bounds including trailing newline (`extend_to_line_bounds`)                                           |
| `Alt+x`                                  | Shrink selection to line bounds excluding trailing line breaks (`shrink_to_line_bounds`)                                             |
| `%`                                      | Select entire buffer                                                                                                                 |
| `h` / `j` / `k` / `l`                    | Move left / down / up / right (`j`/`k` visual line by default; mode-aware selection)                                                 |
| `<Left>` / `<Down>` / `<Up>` / `<Right>` | Directional arrows matching `h`/`j`/`k`/`l` (mode and visual-line aware)                                                             |
| `<Home>` / `<End>`                       | Move to line start / line end (mode-aware selection)                                                                                 |
| `gj` / `gk`                              | Move down / up by physical document line (Stock Helix default)                                                                       |
| `gh`                                     | Move to line start (actual first character)                                                                                          |
| `gs`                                     | Move to first non-whitespace character of line                                                                                       |
| `gl`                                     | Move to line end                                                                                                                     |
| `gw`                                     | Jump to visible word with 2-letter badge overlays (`goto_word`; `Tab` cycles subword/line targets)                                   |
| `gW`                                     | Sticky multi-caret mode: spawn carets at visible targets via jump badges (`add_caret_to_word`, `Tab` cycles targets, `Esc` finishes) |
| `gg`                                     | Move to the top of the buffer                                                                                                        |
| `ge` *(in `g` menu)*                     | Move to the end of the buffer                                                                                                        |
| `gt`                                     | Move to top line of visible window viewport (`goto_window_top`)                                                                      |
| `gc`                                     | Move to center line of visible window viewport (`goto_window_center`)                                                                |
| `gb`                                     | Move to bottom line of visible window viewport (`goto_window_bottom`)                                                                |
| `g\|` / `<count>\|`                      | Move to column within line (1-indexed, default start) (`goto_column`)                                                                |
| `Ctrl+f` / `PageDown`                    | Move page down                                                                                                                       |
| `Ctrl+b` / `PageUp`                      | Move page up                                                                                                                         |
| `Ctrl+d`                                 | Move half page down                                                                                                                  |
| `Ctrl+u`                                 | Move half page up                                                                                                                    |

#### Numeric Count Prefixes (`[count]`)

Helix supports prefixing motions, selections, and editing commands with numbers (`1`–`9` followed by digits) to repeat
them $N$ times. Active pending counts are shown in the status bar widget (e.g. `NOR 5`) and can be cancelled with 
<kbd>Esc</kbd>.

| Key / Sequence        | Target Command                                | Description                                                    |
|-----------------------|-----------------------------------------------|----------------------------------------------------------------|
| `5j` / `5k`           | `move_visual_down` / `move_visual_up`         | Move down / up 5 lines (mode and visual setting aware)         |
| `5h` / `5l`           | `move_char_left` / `move_char_right`          | Move left / right 5 characters                                 |
| `3x`                  | `select_line_below`                           | Select 3 full lines (or extend selection downwards by 3 lines) |
| `3X`                  | `extend_to_line_bounds`                       | Extend selection across 3 lines to whole line bounds           |
| `2w` / `3b` / `2e`    | `move_next_word_start` / `prev` / `end`       | Advance 2 words forward / 3 words backward / 2 word ends       |
| `2W` / `3B` / `2E`    | `move_next_long_word_start` / etc.            | Advance across non-whitespace WORD chunks                      |
| `2fa` / `3tb`         | `find_next_char` / `find_till_char`           | Jump to 2nd occurrence of `a` / till 3rd occurrence of `b`     |
| `2Fa` / `3Tb`         | `find_prev_char` / `find_till_prev_char`      | Jump backward to 2nd `a` / till 3rd `b`                        |
| `100gg` / `50G`       | `goto_line`                                   | Jump directly to line 100 / 50 (1-indexed)                     |
| `15g\|`               | `goto_column`                                 | Jump to column 15 of current line (1-indexed)                  |
| `3]p` / `3[p`         | `goto_next_paragraph` / `goto_prev_paragraph` | Jump 3 paragraphs forward / backward                           |
| `3]f` / `3[f`         | `goto_next_function` / `goto_prev_function`   | Jump 3 functions forward / backward                            |
| `3]d` / `3[d`         | `goto_next_diag` / `goto_prev_diag`           | Jump 3 diagnostics forward / backward                          |
| `3]g` / `3[g`         | `goto_next_change` / `goto_prev_change`       | Jump 3 VCS changes forward / backward                          |
| `2Ctrl+d` / `2Ctrl+u` | `half_page_down` / `half_page_up`             | Scroll half page down / up 2 times                             |
| `3.`                  | `repeat_last_insert`                          | Repeat last inserted text 3 times                              |
| `3u` / `3U`           | `undo` / `redo`                               | Undo / redo 3 changes                                          |
| `3~` / `3\`           | `switch_case` / `switch_to_lowercase`         | Transform case for 3 characters                                |

### Jumplist Navigation

| Key         | Action               | Description                                                           |
|-------------|----------------------|-----------------------------------------------------------------------|
| `Ctrl+o`    | `HelixJumpBackward`  | Jump backward in the jump list (supports count)                       |
| `Ctrl+i`    | `HelixJumpForward`   | Jump forward in the jump list (supports count)                        |
| `Ctrl+s`    | `HelixSaveJump`      | Save current selection to the jump list manually (Normal/Select mode) |
| `space + j` | `HelixJumplistPopup` | Open interactive jumplist picker popup                                |
| `space + U` | `HelixUndotreePopup` | Open interactive undo timeline & inline diff preview                  |

### Selection Manipulation

| Key          | Description                                                                                                               |
|--------------|---------------------------------------------------------------------------------------------------------------------------|
| `_`          | Trim leading and trailing whitespace from every active selection (`trim_selections`)                                      |
| `&`          | Align multi-caret selections into vertical columns by inserting padding whitespace (`align_selections`)                   |
| `K`, `Alt+k` | Prompt for regex pattern and keep only matching selections (`keep_selections`)                                            |
| `Alt+K`      | Prompt for regex pattern and remove matching selections (`remove_selections`)                                             |
| `Alt+:`      | Ensure selections are oriented forward with anchor $\le$ cursor (`ensure_selections_forward`)                             |
| `Alt+_`      | Merge contiguous (touching) or overlapping selections into single spans (`merge_consecutive_selections`)                  |
| `Alt+-`      | Merge all active selections from earliest to latest into a single selection (`merge_all_selections`)                      |
| `Alt+J`      | Join lines inside selection and select the joined space (`join_selections_space`)                                         |
| `Alt+)`      | Rotate text contents forward between multi-carets without moving caret positions (`rotate_selection_contents_forward`)    |
| `Alt+(`      | Rotate text contents backward between multi-carets without moving caret positions (`rotate_selection_contents_backward`)  |
| `C`          | Copy selection to next fitting line, skipping blank or too-short lines (duplicate selection and add caret below)          |
| `Alt+C`      | Copy selection to previous fitting line, skipping blank or too-short lines (duplicate selection and add caret above)      |
| `gW`         | Sticky multi-caret mode: drop/toggle carets on visible words via jump badges (`add_caret_to_word`, until `Esc`)           |
| `;`          | Collapse selection to a single cursor at caret                                                                            |
| `Alt+;`      | Flip selection anchor and cursor                                                                                          |
| `,`          | Remove secondary carets, keeping only primary caret                                                                       |
| `Alt+,`      | Remove primary caret, keeping secondary carets                                                                            |
| `(`          | Rotate main selection backward                                                                                            |
| `)`          | Rotate main selection forward                                                                                             |
| `Alt+s`      | Split selection on newlines                                                                                               |
| `s`          | Select all regex matches inside selections                                                                                |
| `S`          | Split selection into subselections on regex matches                                                                       |
| `v`          | Toggle between `Normal` and `Select` mode                                                                                 |

> **Known difference from stock Helix**: `C` / `Alt+C` checks line lengths **excluding** the trailing `\n`. In stock 
> Helix, `\n` counts as a selectable character at the end of a line, so a 5-character selection such as `miw` on `alpha`
> can copy onto `"beta\n"` with the cursor on the line break—meaning a subsequent `c` or `d` deletes that newline and 
> joins lines. This plugin intentionally excludes `\n` so shorter lines like `beta` are skipped cleanly without risking
> accidental line-break deletion.

> **Semantic Occurrences (Unbound by Default)**: Commands `:select-semantic-occurrences [file|function|class]`,
> `:select-semantic-in-function`, and `:select-semantic-in-class` use IDE symbol resolution to place multi-carets
> strictly on actual semantic references (and the declaration when in scope), ignoring comments, string literals, and
> shadowed variables so you can refactor or edit usages live without opening a modal rename dialog. They ship unbound by
> default and can optionally be bound in `intellij.toml` / `config.toml`:
>
> ```toml
> [keys.space]
> "*" = "select_semantic_occurrences"
> ```

### Shell Filtering & Piping

| Key      | Helix Action          | Command                | Description                                                                    |
|----------|-----------------------|------------------------|--------------------------------------------------------------------------------|
| `\|`     | `shell_pipe`          | `:pipe [cmd]`          | Pipe each selection into an external shell command and replace with its stdout |
| `!`      | `shell_insert_output` | `:insert-output [cmd]` | Execute a shell command and insert its stdout before selections                |
| `Alt+!`  | `shell_append_output` | `:append-output [cmd]` | Execute a shell command and insert its stdout after selections                 |
| `$`      | `shell_keep_pipe`     | `:keep-pipe [cmd]`     | Filter selections by piping into a shell command, keeping only exit code 0     |
| `Alt+\|` | `shell_pipe_to`       | `:pipe-to [cmd]`       | Pipe each selection into a shell command ignoring its output                   |

### Actions on Selection

| Key                                 | Description                                                                                                                                                                                   |
|-------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `d`                                 | Delete active selection & copy to clipboard                                                                                                                                                   |
| `Alt+d`                             | Delete active selection without copying to clipboard (`delete_selection_noyank`)                                                                                                              |
| `c`                                 | Delete active selection, copy to clipboard, and enter `Insert` mode                                                                                                                           |
| `Alt+c`                             | Delete active selection without copying to clipboard, and enter `Insert` mode (`change_selection_noyank`)                                                                                     |
| `y`                                 | Yank (copy) active selection to clipboard / register                                                                                                                                          |
| `p`                                 | Paste clipboard / register after selection or caret (`[count]p` repeats, piece-wise when multi-caret count matches)                                                                           |
| `P`                                 | Paste clipboard / register before selection or caret (`[count]P` repeats, piece-wise when multi-caret count matches)                                                                          |
| `Ctrl+p` / `Ctrl+n` *(after paste)* | Cycle the just-pasted or replaced span through older / newer entries from the yank history ring (`paste_history_prev` / `paste_history_next`)                                                 |
| `"` `<reg>`                         | Select a register for subsequent yank, delete, or paste (`select_register`)                                                                                                                   |
| `r<char>`                           | Replace each selected character (or character under cursor) with `<char>`                                                                                                                     |
| `R`                                 | Replace selection (or character under cursor) with clipboard / register (piece-wise supported)                                                                                                |
| `J`                                 | Join lines inside selection, or join current line with line below                                                                                                                             |
| `.`                                 | Repeat last insert across all active carets, including net edits (`Backspace`, `Enter`, `Ctrl+w`, completions, live templates) and `o`/`O` new-line prefixes (`repeat_last_insert`)           |
| `i`                                 | Enter `Insert` mode at start of selection                                                                                                                                                     |
| `a`                                 | Enter `Insert` mode after caret / selection                                                                                                                                                   |
| `I`                                 | Enter `Insert` mode at line start (first non-blank)                                                                                                                                           |
| `A`                                 | Enter `Insert` mode at line end                                                                                                                                                               |
| `o`                                 | Insert new line below (`EditorStartNewLine`) and enter `Insert` mode                                                                                                                          |
| `O`                                 | Insert new line above (`EditorStartNewLineBefore`) and enter `Insert` mode                                                                                                                    |
| `u`                                 | Undo (`$Undo`)                                                                                                                                                                                |
| `U`                                 | Redo (`$Redo`)                                                                                                                                                                                |
| `Alt+u`                             | Move backward in history (`earlier`, `$Undo`)                                                                                                                                                 |
| `Alt+U`                             | Move forward in history (`later`, `$Redo`)                                                                                                                                                    |
| `Q`                                 | Start / stop recording modal Helix keystrokes into `@` (or `"<reg>Q` for `"a`–`"z`, `"A`–`"Z` to append); reverts to IntelliJ `StartStopMacroRecording` in **IDE ActionMacros (Legacy)** mode |
| `q`                                 | Replay recorded Helix macro from `@` (or `"<reg>q`, supports `[count]`); falls back to IntelliJ `PlaybackLastMacro` when the target register has no Helix macro                               |
| `Ctrl+s` *(in `Insert` mode)*       | Commit undo checkpoint (`commit-undo-checkpoint`)                                                                                                                                             |
| `=`                                 | Reformat code (`ReformatCode`)                                                                                                                                                                |
| `>` / `<`                           | Indent / Unindent selection                                                                                                                                                                   |
| `~`                                 | Switch case of selection (`switch_case`)                                                                                                                                                      |
| `` ` ``                             | Switch selection to lowercase (`switch_to_lowercase`)                                                                                                                                         |
| `Alt+` ``                           | Switch selection to uppercase (`switch_to_uppercase`)                                                                                                                                         |
| `Ctrl+a`                            | Increment integer under cursor or within selection (`increment`, supports `[count]`)                                                                                                          |
| `Ctrl+x`                            | Decrement integer under cursor or within selection (`decrement`, supports `[count]`)                                                                                                          |
| `Escape`                            | Return to `Normal` mode / clear prompts & pending chords (preserves selections & carets by default like stock Helix; `;` / `,` clear them, or configure **Escape Key Behavior**)              |

### Registers & Multi-Caret Piece-Wise Pasting

Helix Keymap provides a full modal register subsystem with authentic multi-caret piece-wise mapping:

| Register  | Key         | Description                                                                     |
|-----------|-------------|---------------------------------------------------------------------------------|
| `"`       | `""`        | Default register (synced with system clipboard if enabled)                      |
| `@`       | `"@`        | Default macro register (`Q` records canonical `@...` sequences here by default) |
| `_`       | `"_`        | Black hole register: deletes/yanks discard silently without touching clipboard  |
| `+` / `*` | `"+` / `"*` | System clipboard register (explicit system copy/paste)                          |
| `0`       | `"0`        | Last yank register                                                              |
| `1`–`9`   | `"1`–`"9`   | Shifted deletion history ring                                                   |
| `a`–`z`   | `"a`–`"z`   | Named registers (use `"A`–`"Z` to append text or macro steps)                   |
| `/`       | `"/`        | Search pattern register (last active search regex)                              |
| `%`       | `"%`        | Current buffer / file name register                                             |
| `#`       | `"#`        | Dynamic selection index register (`0`, `1`, `2`, ... across multi-carets)       |
| `.`       | `".`        | Last inserted text register (inserted during last insert sequence)              |

- **Live Register Preview in Which-Key**: Pressing `"` in Normal/Select mode or `Ctrl+r` in Insert mode pops up
  a live Which-Key overlay showing real-time snippets (`[L]`, `[N sel]`, single-line flattened text up to 36 chars)
  for all populated registers, eliminating guesswork before striking a key.
- **Prompt & Command-Palette Register Insertion (`Ctrl+r <reg>`)**: Inside any inline prompt (`/`, `?`, `s`, `S`,
  `Alt+k`, `Alt+K`, `|`, `!`, `Alt+|`, `$`) or the `:` Command Palette, press `Ctrl+r` (showing `reg?`) followed by any
  register key (`"`, `/`, `%`, `0`–`9`, `a`–`z`, `+`, etc.) to insert its single-line-flattened contents at the prompt
  caret; press <kbd>Esc</kbd> / `Ctrl+c` / `Ctrl+[` to disarm `reg?` without losing your typed input.
- **Yank History Ring & Post-Paste Cycling (`space + "` / `:yank-history` / `Ctrl+p` & `Ctrl+n`)**:
  Recent yanks are stored in a session history ring across open files (default 50 entries, preserving linewise
  markers, source filenames, and multi-caret piece lists; optional local persistence across IDE restarts can be
  enabled in Settings with JetBrains Settings Sync roaming disabled; sensitive files such as `.env` / private keys,
  common token/password patterns, and entries over 64 KB still yank into `"` / `"0` normally but are excluded from
  the history ring). Open the fuzzy preview picker via `space + "` or `:yank-history` (`Enter` to paste after,
  `Alt+P` before, `Alt+R` replace, `Ctrl+y` copy, `Ctrl+d` delete), or press `Ctrl+p` / `Ctrl+n` immediately after
  `p`, `P`, `R`, `space + p/P/R`, or picking from `:yank-history` to swap the pasted span in place across single or
  multiple carets.
- **Piece-wise Multi-Caret Pasting**: When yanking $N$ selections (e.g. across 3 carets), Helix records each selection
  as an individual piece. When pasting into $N$ carets (`p`, `P`, `R`), each caret in document order receives its
  corresponding piece (`pieces[i]`). If caret counts differ, it cleanly falls back to pasting the full concatenated
  block.
- **Selection Enumeration (`"#`)**:
    - In `Normal` mode: `"#p` pastes `"0"`, `"1"`, `"2"`, ... across carets.
    - In `Insert` mode: `Ctrl+r #` inserts the current caret's index directly at each cursor.

### Insert Mode & Terminal / Readline Shortcuts

Essential insert-mode operations matching standard Helix and terminal/readline workflows:

| Key                        | Helix Command            | Description                                                                  |
|----------------------------|--------------------------|------------------------------------------------------------------------------|
| `Ctrl+a`                   | `goto_line_start`        | Move cursor to start of current line (`EditorLineStart`)                     |
| `Ctrl+e`                   | `goto_line_end`          | Move cursor to end of current line (`EditorLineEnd`)                         |
| `Ctrl+h`                   | `delete_char_backward`   | Delete character backward / Backspace (`EditorBackSpace`)                    |
| `Ctrl+d`                   | `delete_char_forward`    | Delete character forward / Delete (`EditorDelete`)                           |
| `Ctrl+w` / `Alt+Backspace` | `delete_word_backward`   | Delete previous word backward without triggering IntelliJ's expand selection |
| `Alt+d` / `Alt+Delete`     | `delete_word_forward`    | Delete next word forward                                                     |
| `Ctrl+u`                   | `kill_to_line_start`     | Delete from cursor to start of current line                                  |
| `Ctrl+k`                   | `kill_to_line_end`       | Delete from cursor to end of current line (deletes newline if at line end)   |
| `Ctrl+r <char>`            | `insert_register`        | Insert contents of register (e.g. `Ctrl+r #` for selection index)            |
| `Ctrl+x`                   | `completion`             | Trigger explicit code completion menu (`CodeCompletion`)                     |
| `Ctrl+p`                   | `signature_help`         | Trigger signature help / parameter info (`ParameterInfo`)                    |
| `Ctrl+s`                   | `commit-undo-checkpoint` | Commit undo checkpoint to break typing history                               |

### Surround & Match Mode (`m` menu)

Built-in surround and textobject functionality matching [Helix Surround](https://docs.helix-editor.com/surround.html)
and [Helix Textobjects](https://docs.helix-editor.com/textobjects.html):

| Key            | Action                     | Description                                                                          |
|----------------|----------------------------|--------------------------------------------------------------------------------------|
| `ms<char>`     | `surround_add`             | Surround active selection (or single character under cursor) with delimiter `<char>` |
| `mr<from><to>` | `surround_replace`         | Replace closest enclosing surround pair `<from>` with `<to>`                         |
| `md<char>`     | `surround_delete`          | Delete closest enclosing surround pair `<char>`                                      |
| `mq`           | `cycle_quotes`             | Cycle innermost enclosing quotes (`'` &rarr; `"` &rarr; `` ` ``) across carets       |
| `mb`           | `cycle_brackets`           | Cycle innermost enclosing brackets (`()` &rarr; `[]` &rarr; `{}`) across carets      |
| `mm`           | `match_bracket`            | Jump to matching bracket                                                             |
| `ma<object>`   | `select_textobject_around` | Select **around** the textobject (e.g. `maw`, `maW`, `map`, `ma(`, `mam`, `maa`)     |
| `mi<object>`   | `select_textobject_inside` | Select **inside** the textobject (e.g. `miw`, `miW`, `mip`, `mi(`, `mim`, `mia`)     |

#### Textobjects Supported

- **`w`** &rarr; Word (`miw` selects inner word; `maw` selects word + trailing or leading whitespace; on whitespace, both select only the single whitespace character under the cursor)
- **`W`** &rarr; WORD (`miW` selects non-whitespace token; `maW` selects token + whitespace; on whitespace, both select only the single whitespace character under the cursor)
- **`p`** &rarr; Paragraph (`mip` selects paragraph lines; `map` includes blank lines)
- **`i`** &rarr; Indentation block (`mii` / `mai` selects all lines indented at the same or deeper level)
- **`e`** &rarr; Entire buffer (`mie` / `mae` selects the entire document)
- **Delimiters**: `(`, `[`, `{`, `<`, `"`, `'`, `` ` `` (e.g. `mi(` selects inside parens; `ma(` includes parens; prefix with a count such as `2ma(` / `2mi{` to expand to outer pairs)
- **`m`** &rarr; Closest enclosing pair / quote (`mim` inside closest pair; `mam` around closest pair; supports `[count]` for nested brackets)
- **`a`** &rarr; Argument / parameter (`mia` inside parameter; `maa` includes delimiter/comma)
- **`f`** &rarr; Function / method (PSI-aware; falls back to enclosing `{...}`)
- **`t`** &rarr; Type / class (PSI-aware; falls back to enclosing `{...}`)
- **`T`** &rarr; Test method (PSI-aware; `miT` selects body, `maT` includes annotations/signature)
- **`x`** &rarr; XML / HTML element (`mix` inside tag content, `max` around full tag)
- **`g`** &rarr; VCS change / diff hunk (`mig` inside change lines, `mag` around change hunk)
- **`c`** &rarr; Comment (PSI-aware comment node or line comment)

#### Supported Delimiters & Aliases

- **Pairs**: `()` (alias `b` or `p`), `[]` (alias `r`), `{}` (alias `B` or `c`), `<>` (alias `a`)
- **Quotes**: `"` (double quote), `'` (single quote), `` ` `` (backtick), or `q` (any quote)
- **Arbitrary Characters**: Any arbitrary delimiter such as `*` (e.g. `*bold*`), `_`, `~`, `/`, etc.
- **Multi-Caret**: Works seamlessly across all active carets simultaneously.

### Deep IntelliJ IDEA Integrations

#### Navigation (`g` menu)

- `gd` &rarr; `goto_definition` (`GotoDeclaration`)
- `gD` &rarr; `goto_declaration` (`GotoDeclarationOnly`)
- `gi` &rarr; `goto_implementation` (`GotoImplementation`)
- `gy` &rarr; `goto_type_definition` (`GotoTypeDeclaration`)
- `gr` &rarr; `goto_reference` (`FindUsages`)
- `gn` &rarr; `goto_next_buffer` (`NextTab`)
- `gp` &rarr; `goto_previous_buffer` (`PreviousTab`)
- `g.` &rarr; `goto_last_modification` (`JumpToLastChange`)
- `gh` &rarr; `goto_line_start` (Line start)
- `gs` &rarr; `goto_first_nonwhitespace` (First non-whitespace character)
- `gl` &rarr; `goto_line_end` (Line end)
- `gt` &rarr; `goto_window_top` (Top visible line in viewport)
- `gT` &rarr; `goto_test` (Toggle between test and subject / implementation)
- `gc` &rarr; `goto_window_center` (Middle visible line in viewport)
- `gb` &rarr; `goto_window_bottom` (Bottom visible line in viewport)
- `gf` &rarr; `goto_file` (Goto file at caret)
- `g|` &rarr; `goto_column <count>` (Goto column within line)
- `gw` &rarr; `goto_word` (Jump to word on screen with overlay badges; mode-aware selection)
- `gW` &rarr; `add_caret_to_word` (Sticky multi-caret mode: spawn/toggle carets on visible words via jump badges until `Esc`)
- `ge` &rarr; `goto_last_line` (Goto end of buffer)
- `gg` &rarr; `goto_line_start_file` (Goto start of buffer)
- `ga` &rarr; `goto_last_accessed_file` (Last accessed file / alternate buffer)
- `gm` &rarr; `goto_last_modified_file` (Last modified file in project)
- `gj` &rarr; `move_line_down` (Move down by physical document line; visual line in Vim mode)
- `gk` &rarr; `move_line_up` (Move up by physical document line; visual line in Vim mode)

#### Interactive Which-Key Floating Menu

Whenever a chord prefix key (<kbd>Space</kbd>, `Ctrl+w`, `"`, `g`, `m`, `[`, `]`, or Insert `Ctrl+r`) is pressed, an
interactive, non-intrusive **Which-Key popup** adapts cleanly to your active IDE theme (with accent-tinted keycaps for
nested submenu prefixes):

- **Zero latency**: Muscle memory stays instant—typing the follow-up key immediately executes the command without
  waiting.
- **Live Register Previews**: Pressing `"` or `Ctrl+r` displays live text snippets for every populated register
  (`default`, `last yank`, `numbered delete history`, `named a–z`, `clipboard`, `search pattern`, `buffer name`,
  `last insert`).
- **Visual discoverability**: Pausing on any chord reveals all available pickers and actions in authentic Helix
  `snake_case`.
- **Interactive hint toggle**: Pressing <kbd>Tab</kbd> or clicking the header badge dynamically toggles between Helix
  commands and IntelliJ Action IDs in real time.
- **Action inspection on hover**: Hovering over any row displays a tooltip with the underlying IntelliJ Action ID.
- **Configurable**: Can be enabled/disabled or configured for default hint mode via **Settings &rarr; Helix Keymap**.
- **Single-key & click dispatch**: Pressing any highlighted key or clicking any option directly executes the action.
- **Cancelable**: Pressing <kbd>Esc</kbd> or clicking outside dismisses the menu and restores `Normal` mode.

#### Window & Split Management (`Ctrl+w` / `space + w`)

| Key                                     | Helix Command      | IntelliJ Action          | Description                                            |
|-----------------------------------------|--------------------|--------------------------|--------------------------------------------------------|
| `Ctrl+w v` / `space + w v`              | `vsplit`           | `SplitVertically`        | Vertical editor split                                  |
| `Ctrl+w s` / `space + w s`              | `hsplit`           | `SplitHorizontally`      | Horizontal editor split                                |
| `Ctrl+w n v` / `space + w n v`          | `vsplit_new`       | `SplitVertically`        | Open new scratch in vertical split                     |
| `Ctrl+w n s` / `space + w n s`          | `hsplit_new`       | `SplitHorizontally`      | Open new scratch in horizontal split                   |
| `Ctrl+w f` / `space + w f`              | `goto_file_hsplit` | `SplitHorizontally`      | Open file / declaration in horizontal split            |
| `Ctrl+w F` / `space + w F`              | `goto_file_vsplit` | `SplitVertically`        | Open file / declaration in vertical split              |
| `Ctrl+w t` / `space + w t`              | `transpose_view`   | `ChangeSplitOrientation` | Toggle split orientation (horizontal/vertical)         |
| `Ctrl+w h` / `space + w h`              | `jump_view_left`   | `PrevSplitter`           | Focus split to the left (or left docked tool window)   |
| `Ctrl+w j` / `space + w j`              | `jump_view_down`   | `NextSplitter`           | Focus split below (or bottom docked tool window)       |
| `Ctrl+w k` / `space + w k`              | `jump_view_up`     | `PrevSplitter`           | Focus split above (or top docked tool window)          |
| `Ctrl+w l` / `space + w l`              | `jump_view_right`  | `NextSplitter`           | Focus split to the right (or right docked tool window) |
| `Ctrl+w w` / `space + w w`              | `jump_next_view`   | `NextSplitter`           | Cycle focus to next split window                       |
| `Ctrl+w W` / `space + w W`              | `jump_prev_view`   | `PrevSplitter`           | Cycle focus to previous split window                   |
| `Ctrl+w H` / `J` / `K` / `L`            | `swap_view_*`      | `ChangeSplitOrientation` | Swap split orientation                                 |
| `Ctrl+w q` / `Ctrl+w c` / `space + w q` | `wclose`           | `Unsplit`                | Close active split                                     |
| `Ctrl+w o` / `space + w o`              | `wonly`            | `UnsplitAll`             | Close all other splits                                 |
| `Ctrl+w m` / `space + w m`              | `wmaximize`        | `MaximizeEditorInSplit`  | Maximize active split / toggle full window             |

*(In Helix, `space + w` is an exact alias for `Ctrl+w`, allowing split and window navigation without holding Ctrl.
Holding Ctrl during chords, e.g. `Ctrl+w Ctrl+v`, `Ctrl+w Ctrl+w`, etc. is also fully supported. For saving, use `:w` /
`:wa` or `Ctrl+s`.)*

#### View Mode (`z` / `Z`)

| Key         | Helix Command           | Description                                       |
|-------------|-------------------------|---------------------------------------------------|
| `zz` / `zc` | `align_view_center`     | Center current selection vertically in viewport   |
| `zt`        | `align_view_top`        | Align current selection to top of viewport        |
| `zb`        | `align_view_bottom`     | Align current selection to bottom of viewport     |
| `zm`        | `align_view_middle`     | Center current selection horizontally in viewport |
| `zj`        | `scroll_down`           | Scroll viewport downwards                         |
| `zk`        | `scroll_up`             | Scroll viewport upwards                           |
| `zd`        | `page_cursor_half_down` | Scroll viewport half page down                    |
| `zu`        | `page_cursor_half_up`   | Scroll viewport half page up                      |
| `zf`        | `page_down`             | Scroll viewport page down                         |
| `zF`        | `page_up`               | Scroll viewport page up                           |

*(Note: `Z` enters sticky view mode where view and scroll actions can be repeated without re-typing `z` until `Esc` is
pressed. Code folding is available via `:fold`, `:unfold`, `:fold-all`, and `:unfold-all` commands.)*

#### Pickers & Space Menu (`space`)

| Key                       | Helix Command                              | IntelliJ Action                              | Description                                            |
|---------------------------|--------------------------------------------|----------------------------------------------|--------------------------------------------------------|
| `space + f`               | `file_picker`                              | `GotoFile`                                   | Dedicated fuzzy file picker                            |
| `space + F`               | `file_picker_in_current_directory`         | —                                            | Open fuzzy file picker in current buffer's directory   |
| `space + b`               | `buffer_picker`                            | `jp.titze.intellij.helix.bufferPicker`       | Open Helix buffer picker (open splits + recent files, `Ctrl+d` close; configurable to `RecentFiles`) |
| `space + B`               | `recent_locations`                         | `RecentLocations`                            | Open recent visited and edited locations picker        |
| `space + /`               | `global_search`                            | `jp.titze.intellij.helix.globalSearchPicker` / `FindInPath` | Helix Global Search Picker (live grep with preview, glob filter, `Ctrl+v`/`Ctrl+s` splits, `Ctrl+g` Find window; opt-out to `FindInPath`) |
| `space + j`               | `jumplist_picker`                          | —                                            | Open interactive jumplist picker popup                 |
| `space + U`               | `undotree`                                 | —                                            | Open keyboard undo timeline & inline diff preview (`LocalHistory` + `UndoManager`) |
| `space + e`               | `file_explorer`                            | `ActivateProjectToolWindow`                  | Open / toggle project file explorer tool window        |
| `space + E` / `space + .` | `file_explorer_buffer`                     | `SelectInProjectView`                        | Reveal active buffer file in project explorer tree     |
| `space + g`               | `changed_file_picker`                      | `ActivateVersionControlToolWindow`           | Open / toggle Git version control changes window       |
| `space + s`               | `symbol_picker`                            | `FileStructurePopup`                         | Document symbols / outline picker                      |
| `space + S`               | `workspace_symbol_picker`                  | `GotoSymbol`                                 | Workspace-wide symbol picker across AST                |
| `space + d`               | `diagnostics_picker`                       | `jp.titze.intellij.helix.diagnosticsPicker`  | Open file diagnostics picker (all errors/warnings in file; configurable to `ShowErrorDescription`) |
| `space + D`               | `workspace_diagnostics_picker`             | `ActivateProblemsViewToolWindow`             | Workspace diagnostics (IntelliJ Problems panel)        |
| `space + a`               | `code_action`                              | `ShowIntentionActions`                       | Code actions & quick-fixes (Alt+Enter)                 |
| `space + r`               | `rename_symbol`                            | `RenameElement`                              | Refactor rename symbol                                 |
| `space + m`               | `refactor_menu`                            | —                                            | Open interactive Refactoring submenu                   |
| `space + t`               | `test_menu`                                | —                                            | Open interactive Testing & TDD submenu                 |
| `space + v`               | `vcs_menu`                                 | —                                            | Open interactive Version Control / Git submenu         |
| `space + c`               | `toggle_comments`                          | `CommentByLineComment`                       | Toggle line comments on selection or line              |
| `space + C`               | `toggle_block_comments`                    | `CommentByBlockComment`                      | Toggle block comments on selection                     |
| `space + h`               | `select_references_to_symbol_under_cursor` | `FindUsages`                                 | Find symbol references / usages across project         |
| `space + w`               | `window_mode`                              | —                                            | Window mode menu (alias for `Ctrl+w`)                  |
| `space + W`               | `toolwindow_switcher`                      | `jp.titze.intellij.helix.toolWindowSwitcher` | Dynamic tool window switcher popup                     |
| `space + y`               | `yank_to_clipboard`                        | —                                            | Yank active selections to system clipboard             |
| `space + Y`               | `yank_main_selection_to_clipboard`         | —                                            | Yank main selection to system clipboard                |
| `space + p`               | `paste_clipboard_after`                    | —                                            | Paste system clipboard after cursor / selection        |
| `space + P`               | `paste_clipboard_before`                   | —                                            | Paste system clipboard before cursor / selection       |
| `space + R`               | `replace_selections_with_clipboard`        | —                                            | Replace current selections with system clipboard       |
| `space + k`               | `hover`                                    | `QuickJavaDoc`                               | Hover documentation popup                              |
| `space + G`               | `dap`                                      | —                                            | Open interactive Debug (DAP) submenu                   |
| `space + 1..5`            | `harpoon_jump_1..5`                        | —                                            | Jump directly to Harpoon quick slot 1–5                |
| `space + H`               | `harpoon_menu`                             | —                                            | Open interactive Harpoon / Quick slots submenu         |
| `space + "`               | `yank_history`                             | `jp.titze.intellij.helix.yankHistoryPicker`  | Open yank history ring picker with multi-caret preview            |
| `space + '`               | `last_picker`                              | —                                            | Re-open last active space picker                       |
| `space + ?`               | `command_palette`                          | `GotoAction`                                 | Action / command palette picker                        |

#### Harpoon & Quick Slots (`space + H` / `space + 1..5`)

| Key                | Helix Command         | Description                                                   |
|--------------------|-----------------------|---------------------------------------------------------------|
| `space + 1..5`     | `harpoon_jump_1..5`   | Jump directly to quick slot 1–5 in constant time              |
| `space + H 1..5`   | `harpoon_jump_1..5`   | Jump to slot 1–5 with Which-Key file & line preview           |
| `space + H a`      | `harpoon_pin`         | Pin current file & cursor to first available slot             |
| `space + H s 1..5` | `harpoon_set_1..5`    | Pin current file & cursor to specific slot 1–5                |
| `space + H d 1..5` | `harpoon_delete_1..5` | Clear quick slot 1–5                                          |
| `space + H H`      | `harpoon_popup`       | Open floating card UI (reorder `J`/`K`, delete `d`, jump 1-5) |

> **Persistence & Dynamic Shift Tracking**: Pinned slots are automatically saved to `.idea/workspace.xml` across IDE
> restarts and Git branch switches (zero Git pollution). Pinned lines use dynamic `RangeMarker` pointers that adjust 
> line numbers automatically as code is modified. If a file is absent or on another Git branch, the slot is 
> non-destructively preserved with an `[other branch]` badge in the card UI and Which-Key.

#### Debugging & DAP (`space + G`)

| Key           | Helix Command           | IntelliJ Action           | Description                         |
|---------------|-------------------------|---------------------------|-------------------------------------|
| `space + G b` | `dap_toggle_breakpoint` | `ToggleLineBreakpoint`    | Toggle breakpoint on current line   |
| `space + G c` | `dap_continue`          | `Resume`                  | Continue / resume program execution |
| `space + G s` | `dap_step_in`           | `StepInto`                | Step into function or method        |
| `space + G n` | `dap_next`              | `StepOver`                | Step over next statement            |
| `space + G o` | `dap_step_out`          | `StepOut`                 | Step out of current stack frame     |
| `space + G p` | `dap_pause`             | `Pause`                   | Pause program execution             |
| `space + G l` | `dap_launch`            | `Debug`                   | Launch active debug target          |
| `space + G r` | `dap_restart`           | `Rerun`                   | Restart debugging session           |
| `space + G R` | `run`                   | `RunClass`                | Run without debugger                |
| `space + G t` | `dap_terminate`         | `Stop`                    | Terminate debug session             |
| `space + G v` | `dap_variables`         | `ActivateDebugToolWindow` | Focus debug panel & variables       |
| `space + G k` | `dap_evaluate`          | `EvaluateExpression`      | Evaluate expression popup           |
| `space + G e` | `dap_edit_condition`    | `EditBreakpoint`          | Edit breakpoint condition and log   |
| `space + G B` | `dap_view_breakpoints`  | `ViewBreakpoints`         | View all breakpoints manager        |

#### Refactoring & Code Actions (`space + m`)

| Key           | Helix Command       | IntelliJ Action                     | Description                                            |
|---------------|---------------------|-------------------------------------|--------------------------------------------------------|
| `space + m v` | `extract_variable`  | `IntroduceVariable`                 | Extract selection or expression into variable          |
| `space + m m` | `extract_method`    | `ExtractMethod`                     | Extract selection or statements into method / function |
| `space + m c` | `extract_constant`  | `IntroduceConstant`                 | Extract selection into constant field                  |
| `space + m f` | `extract_field`     | `IntroduceField`                    | Extract expression into class property / field         |
| `space + m p` | `extract_parameter` | `IntroduceParameter`                | Turn expression into function parameter                |
| `space + m i` | `inline`            | `Inline`                            | Inline variable, method, or constant at caret          |
| `space + m s` | `change_signature`  | `ChangeSignature`                   | Refactor function / method parameters & signature      |
| `space + m r` | `rename_symbol`     | `RenameElement`                     | Refactor rename symbol                                 |
| `space + m M` | `move`              | `Move`                              | Move symbol, class, or file to package / directory     |
| `space + m w` | `surround_with`     | `SurroundWith`                      | Wrap selection in template (`try/catch`, `if`, etc.)   |
| `space + m o` | `override_methods`  | `OverrideMethods`                   | Generate / override superclass methods                 |
| `space + m I` | `implement_methods` | `ImplementMethods`                  | Implement interface methods                            |
| `space + m g` | `generate`          | `Generate`                          | Generate code (constructors, getters/setters, etc.)    |
| `space + m d` | `safe_delete`       | `SafeDelete`                        | Safely remove unused symbol with usage checking        |
| `space + m u` | `pull_up`           | `MembersPullUp`                     | Pull members up to superclass or interface             |
| `space + m D` | `push_down`         | `PushMembersDown`                   | Push members down to subclasses                        |
| `space + m ?` | `refactor_this`     | `Refactorings.QuickListPopupAction` | Open IntelliJ "Refactor This..." quick picker          |

#### Testing & TDD (`space + t`)

| Key           | Helix Command       | IntelliJ Action                    | Description                                               |
|---------------|---------------------|------------------------------------|-----------------------------------------------------------|
| `space + t t` | `test_run`          | `RunClass` / `Run`                 | Run test method or class at caret (context runner)        |
| `space + t r` | `test_run`          | `RunClass` / `Run`                 | Run test method or class at caret (alias)                 |
| `space + t d` | `test_debug`        | `DebugClass` / `Debug`             | Debug test method or class at caret                       |
| `space + t l` | `test_rerun`        | `Rerun`                            | Rerun last execution                                      |
| `space + t f` | `test_rerun_failed` | `RerunFailedTests`                 | Rerun failed tests                                        |
| `space + t c` | `test_coverage`     | `RunCoverage` / `Coverage`         | Run test with code coverage                               |
| `space + t a` | `goto_test`         | `GotoTest`                         | Toggle between test and subject (implementation) file     |

#### Version Control & Git (`space + v`)

| Key Stroke    | Helix Command       | Target Action                      | Description                                            |
|---------------|---------------------|------------------------------------|--------------------------------------------------------|
| `space + v r` | `vcs_rollback_hunk` | `Vcs.RollbackChangedLines`         | Rollback / revert VCS change hunk under caret          |
| `space + v d` | `vcs_diff`          | `Compare.SameVersion`              | Show diff for active file / selection                  |
| `space + v h` | `vcs_file_history`  | `Vcs.ShowTabbedFileHistory`        | Show Git/VCS file history                              |
| `space + v s` | `vcs_stash`         | `Git.Stash`                        | Git stash changes dialog                               |
| `space + v u` | `vcs_unstash`       | `Git.Unstash`                      | Git unstash changes dialog                             |
| `space + v b` | `vcs_blame`         | `Annotate`                         | Toggle Git blame annotations in gutter                 |
| `space + v c` | `vcs_commit`        | `CheckinProject`                   | Open Git commit tool window or dialog                  |
| `space + v p` | `vcs_push`          | `Vcs.Push`                         | Push commits to remote                                 |
| `space + v P` | `vcs_pull`          | `Vcs.UpdateProject`                | Pull / update project from remote                      |
| `space + v l` | `vcs_log`           | `Vcs.Show.Log`                     | Open VCS / Git log window                              |
| `space + v B` | `vcs_branches`      | `Git.Branches`                     | Open Git branches popup                                |
| `space + v v` | `vcs_preview_hunk`  | —                                  | Preview VCS change hunk in a floating diff card        |
| `space + v a` | `vcs_stage_hunk`    | —                                  | Stage or unstage VCS change hunk in the Git index      |
| `space + v ?` | `vcs_menu`          | `Vcs.QuickListPopupAction`         | Open IntelliJ VCS operations quick popup               |

#### Unimpaired Navigation (`[` / `]`)

| Forward (`]`) | Backward (`[`) | Helix Command                                           | Description                                         |
|---------------|----------------|---------------------------------------------------------|-----------------------------------------------------|
| `]f`          | `[f`           | `goto_next_function` / `goto_prev_function`             | Next / previous function or method                  |
| `]c`          | `[c`           | `goto_next_comment` / `goto_prev_comment`               | Next / previous comment                             |
| `]t`          | `[t`           | `goto_next_class` / `goto_prev_class`                   | Next / previous class or type                       |
| `]a`          | `[a`           | `goto_next_parameter` / `goto_prev_parameter`           | Next / previous parameter                           |
| `]T`          | `[T`           | `goto_next_test` / `goto_prev_test`                     | Next / previous test method                         |
| `]p`          | `[p`           | `goto_next_paragraph` / `goto_prev_paragraph`           | Next / previous paragraph (blank line)              |
| `]g`          | `[g`           | `goto_next_change` / `goto_prev_change`                 | Next / previous VCS change marker                   |
| `]G`          | `[G`           | `goto_last_change` / `goto_first_change`                | Last / first VCS change marker                      |
| `]C`          | `[C`           | `goto_next_conflict` / `goto_prev_conflict`             | Next / previous merge conflict (marker fallback)    |
| `]d`          | `[d`           | `goto_next_diag` / `goto_prev_diag`                     | Next / previous diagnostic error                    |
| `]D`          | `[D`           | `goto_last_diag` / `goto_first_diag`                    | Last / first diagnostic error                       |
| `]Space`      | `[Space`       | `add_newline_below` / `add_newline_above`               | Add empty line below / above                        |
| `]b`          | `[b`           | `goto_next_buffer` / `goto_prev_buffer`                 | Next / previous editor tab                          |
| `]e`          | `[e`           | `goto_next_entry` / `goto_prev_entry`                   | Next / previous entry in list, table, array, or map |
| `]s`          | `[s`           | `goto_next_spelling_error` / `goto_prev_spelling_error` | Next / previous spelling error                      |
| `]x`          | `[x`           | `goto_next_xml_element` / `goto_prev_xml_element`       | Next / previous XML/HTML tag or element             |

#### Code AST & Inspection

- `Alt+o` &rarr; Expand structural selection via PSI hierarchy (`SelectWordAtCaret`)
- `Alt+i` &rarr; Shrink structural selection (`UnselectWordAtCaret`)
- `Alt+p` / `Alt+Left` &rarr; Select previous sibling AST element (`select_prev_sibling`)
- `Alt+n` / `Alt+Right` &rarr; Select next sibling AST element (`select_next_sibling`)
- `Alt+Shift+p` / `Alt+Shift+Left` &rarr; Swap AST element with previous sibling (`swap_prev_sibling`)
- `Alt+Shift+n` / `Alt+Shift+Right` &rarr; Swap AST element with next sibling (`swap_next_sibling`)
- `space + m S` &rarr; Split delimited PSI node to multi-line (`psi_split`)
- `space + m J` &rarr; Join delimited PSI node to single-line (`psi_join`)
- `Alt+b` &rarr; Move to start of parent AST node (`move_parent_node_start`)
- `Alt+e` &rarr; Move to end of parent AST node (`move_parent_node_end`)
- `Alt+a` &rarr; Select all sibling AST elements (`select_all_siblings`)
- `Alt+I` &rarr; Select all direct children AST elements (`select_all_children`)
- `Ctrl+c` &rarr; Toggle line comment (`CommentByLineComment`)

#### Command Picker (`:`)

Press `:` in Normal mode to open the interactive **Helix Command Picker**, styled with the signature cyan prompt (`:`),
live fuzzy suggestions, and keyboard navigation (<kbd>↑</kbd>/<kbd>↓</kbd>, <kbd>Tab</kbd> to complete a command and enter
its parameters while keeping syntax hints visible, <kbd>Enter</kbd> to execute):

- `:w [path]` / `:write [path]` / `:w!` &rarr; Save all files (`SaveAll`), or write the active buffer to `<path>` (creating parent directories, prompting before overwrite unless `:w!`)
- `:mv <newNameOrPath>` / `:mv!` &rarr; Rename or move the current file (refactoring project references where applicable; `:mv!` overwrites existing target)
- `:rm [path]` / `:rm!` &rarr; Delete the active buffer's file or `<path>` using IDE Safe Delete / confirmation (`:rm!` skips prompt)
- `:mkdir <dir>` &rarr; Create a directory (and any missing parents) relative to `:cd` working directory
- `:update` / `:u` &rarr; Save all modified files (`SaveAll`)
- `:q` / `:quit` &rarr; Close active tab (`CloseContent`)
- `:wq` / `:x` / `:exit` / `:xit` &rarr; Save all and close active tab
- `:wa` &rarr; Save all modified buffers (`SaveAll`)
- `:qa` &rarr; Close all editors (`CloseAllEditors`)
- `:vsp` / `:vsplit` &rarr; Split editor vertically
- `:sp` / `:hsplit` &rarr; Split editor horizontally
- `:unsplit` / `:only` &rarr; Close all other splits (`UnsplitAll`)
- `:close-split` / `:close` &rarr; Close active split (`Unsplit`)
- `:swap-split` / `:change-split-orientation` / `:transpose-view` &rarr; Swap split orientation
  (`ChangeSplitOrientation`)
- `:goto-file-hsplit` / `:hsplit-new` &rarr; Open declaration or file at cursor in a horizontal split
- `:goto-file-vsplit` / `:vsplit-new` &rarr; Open declaration or file at cursor in a vertical split
- `:format` &rarr; Reformat code (`ReformatCode`)
- `:extract-variable` / `:var` &rarr; Extract selection into variable (`IntroduceVariable`, `space + m v`)
- `:extract-method` / `:method` &rarr; Extract selection into method / function (`ExtractMethod`, `space + m m`)
- `:extract-constant` / `:const` &rarr; Extract selection into constant field (`IntroduceConstant`, `space + m c`)
- `:extract-field` / `:field` &rarr; Extract expression into class field (`IntroduceField`, `space + m f`)
- `:extract-parameter` / `:param` &rarr; Turn expression into parameter (`IntroduceParameter`, `space + m p`)
- `:inline` &rarr; Inline variable, method, or constant (`Inline`, `space + m i`)
- `:change-signature` / `:cs` &rarr; Refactor method signature & parameters (`ChangeSignature`, `space + m s`)
- `:move` &rarr; Move symbol or file (`Move`, `space + m M`)
- `:override` &rarr; Override superclass methods (`OverrideMethods`, `space + m o`)
- `:implement` &rarr; Implement interface methods (`ImplementMethods`, `space + m I`)
- `:surround-with` / `:surround` &rarr; Surround selection with template (`SurroundWith`, `space + m w`)
- `:refactor-this` / `:refactor` &rarr; Open Refactor This popup menu (`Refactorings.QuickListPopupAction`, `space + m ?`)
- `:generate` / `:gen` &rarr; Generate constructors, getters, setters, etc. (`Generate`, `space + m g`)
- `:safe-delete` / `:safe_delete` &rarr; Safely delete unused symbols with usage checking (`SafeDelete`, `space + m d`)
- `:pull-up` / `:pull_up` &rarr; Pull members up to superclass or interface (`MembersPullUp`, `space + m u`)
- `:push-down` / `:push_down` &rarr; Push members down to subclasses (`PushMembersDown`, `space + m D`)
- `:fold` &rarr; Fold block under cursor (`CollapseRegion`)
- `:unfold` &rarr; Unfold block under cursor (`ExpandRegion`)
- `:fold-all` / `:fold_all` &rarr; Fold all methods and classes in file (`CollapseAllRegions`)
- `:unfold-all` / `:unfold_all` &rarr; Expand all folds in file (`ExpandAllRegions`)
- `:optimize-imports` / `:oi` &rarr; Optimize imports (`OptimizeImports`)
- `:cleanup` / `:clean` &rarr; Format code and optimize imports (`ReformatWithCodeCleanup`)
- `:goto-test` / `:test` &rarr; Jump to test or code under test (`GotoTest`)
- `:test-run` / `:test-at-caret` &rarr; Run test method or class at caret (`RunClass` / `Run`, `space + t t`)
- `:test-debug` &rarr; Debug test method or class at caret (`DebugClass` / `Debug`, `space + t d`)
- `:test-rerun-failed` / `:rerun-failed` &rarr; Rerun failed tests (`RerunFailedTests`, `space + t f`)
- `:test-coverage` / `:coverage` &rarr; Run test with code coverage (`RunCoverage` / `Coverage`, `space + t c`)
- `:goto-declaration` / `:declaration` &rarr; Jump to declaration (`GotoDeclarationOnly`)
- `:goto-definition` / `:definition` &rarr; Jump to definition or declaration (`GotoDeclaration`)
- `:goto-prev-spelling-error` / `:prev-spelling-error` &rarr; Jump to previous spelling error
  (`GotoPreviousSpellingError`)
- `:goto-next-spelling-error` / `:next-spelling-error` &rarr; Jump to next spelling error (`GotoNextSpellingError`)
- `:goto-prev-entry` / `:prev-entry` &rarr; Jump to previous entry in list/table/array/map (`[e`)
- `:goto-next-entry` / `:next-entry` &rarr; Jump to next entry in list/table/array/map (`]e`)
- `:move-line-up` &rarr; Move active line or selection up (`MoveLineUp`)
- `:move-line-down` &rarr; Move active line or selection down (`MoveLineDown`)
- `:earlier [time|count]` / `:undo-earlier [time|count]` &rarr; Move backward in history (`Alt+u`, or e.g. `:earlier 5m`, `:earlier 3`)
- `:later [time|count]` / `:redo-later [time|count]` &rarr; Move forward in history (`Alt+U`, or e.g. `:later 5m`, `:later 3`)
- `:undotree` / `:undo-tree` / `:undo-timeline` &rarr; Open keyboard undo timeline & inline diff preview (`space + U`)
- `:reload` / `:rl` &rarr; Discard unsaved changes and reload current buffer from disk
- `:reload-all` / `:rla` &rarr; Discard unsaved changes and reload all open buffers from disk
- `:write-quit-all` / `:wqa` / `:xa` (and `!` aliases `:q!`, `:qa!`, `:wq!`, `:wqa!`) &rarr; Save all modified files and close all tabs
- `:character-info` / `:char` &rarr; Show Unicode codepoint and UTF-8 bytes for the character at the caret
- `:open` / `:edit` / `:e [file]` / `:file-picker` &rarr; Open fuzzy file picker (`GotoFile`) or open file by path
- `:file-picker-in-current-directory` &rarr; Open fuzzy file picker in current buffer's directory
- `:buffer` / `:b` &rarr; Open Helix buffer picker (supports `Ctrl+d` in-picker closing, or legacy `RecentFiles`)
- `:diagnostics` / `:diag` / `:file-diagnostics` &rarr; Open Helix file diagnostics picker (`space + d`)
- `:buffer-close` / `:bc` / `:bclose` &rarr; Close active tab (`CloseContent`)
- `:buffer-close-others` / `:bco` / `:bcloseother` &rarr; Close all other tabs (`CloseAllEditorsButActive`)
- `:buffer-close-all` / `:bca` / `:bcloseall` &rarr; Close all editor tabs (`CloseAllEditors`)
- `:close-to-right` / `:buffer-close-right` / `:bcr` &rarr; Close tabs to the right of active tab (`CloseAllToTheRight`)
- `:close-unmodified` / `:buffer-close-unmodified` / `:bcu` &rarr; Close all unmodified tabs (`CloseAllUnmodifiedEditors`)
- `:buffer-next` / `:bn [count]` &rarr; Switch to next buffer / tab (`NextTab`)
- `:buffer-previous` / `:bp [count]` &rarr; Switch to previous buffer / tab (`PreviousTab`)
- `:new [buffer|file]` / `:n [buffer|file]` &rarr; Create new scratch file / buffer (respects `scratch-mode`: `NewScratchFile` or `NewScratchBuffer`)
- `:new-buffer` / `:scratch-buffer` &rarr; Create instant plain-text scratch buffer (`NewScratchBuffer`)
- `:scratchpad [project|vsplit|hsplit|append]` / `:pad` &rarr; Open or toggle the persistent Markdown scratchpad (`helix-scratchpad.md` in IntelliJ's `scratches/` directory), or pass `project` / `vsplit` / `hsplit` / `append` (unbound by default; bindable as `scratchpad`, `scratchpad_project`, `scratchpad_vsplit`, `scratchpad_hsplit`, `scratchpad_append`, `scratchpad_project_append`)
- `:scratchpad-project` / `:scratchpad-vsplit` / `:scratchpad-hsplit` &rarr; Open or toggle the project scratchpad or open the global scratchpad in a vertical/horizontal split
- `:scratchpad-append` / `:scratchpad-project-append` &rarr; Append active selections (or current line) as a language-fenced Markdown code block to the global or project scratchpad without leaving your current tab
- `:reopen-closed-tab` / `:reopen` &rarr; Reopen last closed editor tab (`ReopenClosedTab`)
- `:grep` / `:global-search` / `:rg` &rarr; Open Helix Global Search Picker (live project-wide grep with preview, globs, splits, and `Ctrl+g` Find window export)
- `:find` &rarr; Find in project files (Helix Global Search Picker or legacy `FindInPath`)
- `:commit-undo-checkpoint` / `:checkpoint` &rarr; Commit undo checkpoint to break typing history
- `:toggle-helix` &rarr; Toggle Helix modal editing globally on or off
- `:set-option <key> <value>` / `:set <key> <value>` (or `:set <key>=<value>`) &rarr; Set runtime or editor option
  (`soft-wrap.enable`, `inlay-hints.enable`, `whitespace.render`, `line-number`, `sticky-context`, `breadcrumbs.enable`,
  `search-ui`, `line-nav`, `scratch-mode`, `buffer-picker`, `diagnostics-picker`, `color-modes`, `cursor-tint`)
- `:get-option <key>` / `:get <key>` &rarr; Inspect effective `[editor]` option value and its provenance source
- `:toggle-option <key> [val1 val2 ...]` / `:toggle <key> [val1 val2 ...]` &rarr; Toggle runtime or editor option on/off,
  or cycle through space-separated values (e.g. `:toggle line-number relative absolute`, `:toggle whitespace.render all none`)
- `:toggle-color-modes` / `:color-modes` &rarr; Toggle mode-colored status pill (`color-modes = true|false`)
- `:toggle-cursor-tint` / `:cursor-tint` &rarr; Toggle editor cursor tint matching mode color (`cursor-tint = true|false`)
- `:toggle-soft-wrap` / `:soft-wrap` / `:wrap` &rarr; Toggle visual soft-wrapping in active editor
- `:toggle-inlay-hints` / `:inlay-hints` / `:hints` &rarr; Toggle inlay parameter and type hints
- `:toggle-sticky-context` / `:sticky-context` / `:sticky-lines` &rarr; Toggle sticky context header lines
- `:toggle-line-numbers` / `:line-numbers` / `:numbers` &rarr; Toggle gutter line numbers
- `:toggle-relative-line-numbers` / `:relative-numbers` / `:rnu` &rarr; Toggle relative / smart line numbers
- `:toggle-render-whitespace` / `:whitespace` / `:whitespaces` &rarr; Toggle whitespace character rendering
- `:toggle-breadcrumbs` / `:breadcrumbs` &rarr; Toggle editor breadcrumbs navigation
- `:toggle-search-ui` / `:search-ui` &rarr; Toggle between Stock Helix inline bar and Popup dialog
  (also `:set-option search-ui inline|popup` or `:set search-ui inline|popup`)
- `:toggle-scratch-mode` / `:scratch-mode` &rarr; Toggle scratch split mode
  (also `:set-option scratch-mode interactive|buffer`)
- `:toggle-line-nav` / `:line-nav` &rarr; Toggle line navigation mode (Stock visual vs Vim physical)
  (also `:set-option line-nav helix|vim`)
- `:toggle-buffer-picker` / `:buffer-picker-mode` &rarr; Toggle `space + b` / `:b` between Helix Buffer Picker and legacy `RecentFiles`
  (also `:set-option buffer-picker helix|ide` or `:set-buffer-picker-helix` / `:set-buffer-picker-ide`)
- `:toggle-diagnostics-picker` / `:diagnostics-picker-mode` &rarr; Toggle `space + d` between Helix File Diagnostics Picker and legacy `ShowErrorDescription`
  (also `:set-option diagnostics-picker helix|ide` or `:set-diagnostics-picker-helix` / `:set-diagnostics-picker-ide`)
- `:toggle-global-search-picker` / `:search-picker-mode` &rarr; Toggle `space + /` between Helix Global Search Picker and legacy `FindInPath`
  (also `:set-global-search-picker-helix` / `:set-global-search-picker-ide`)
- `:jumps` &rarr; Open interactive jumplist picker
- `:reg` / `:registers` &rarr; Open interactive registers picker popup
- `:yank-history` / `:yh` / `:yanks` &rarr; Open yank history ring picker with multi-line & multi-caret preview (`space + "`)
- `:clear-yank-history` &rarr; Clear all entries from the yank history ring
- `:increment` / `:inc` &rarr; Increment integer under cursor or within selection (`Ctrl+a`)
- `:decrement` / `:dec` &rarr; Decrement integer under cursor or within selection (`Ctrl+x`)
- `:trim-selections` / `:trim_selections` &rarr; Trim whitespace from selections (`_`)
- `:align-selections` / `:align_selections` &rarr; Align selections into columns by inserting whitespace (`&`)
- `:keep-selections` / `:keep_selections` &rarr; Filter selections by regex, keeping matching (`K` / `Alt+k`)
- `:remove-selections` / `:remove_selections` &rarr; Filter selections by regex, removing matching (`Alt+K`)
- `:hover` &rarr; Show hover documentation popup (`space + k`)
- `:ensure-selections-forward` / `:ensure_selections_forward` &rarr; Flip backward selections forward (`Alt+:`)
- `:merge-selections` / `:merge_consecutive_selections` &rarr; Merge contiguous or overlapping selections (`Alt+_`)
- `:merge-all-selections` &rarr; Merge all active selections from earliest to latest into a single selection (`Alt+-`)
- `:join-selections-space` &rarr; Join lines inside selection and select the joined space (`Alt+J`)
- `:yank-join` &rarr; Join all active selections with separator and yank to clipboard/register
- `:delete-noyank` / `:d!` &rarr; Delete selection without copying to clipboard (`Alt+d`)
- `:change-noyank` / `:c!` &rarr; Change selection without copying to clipboard (`Alt+c`)
- `:repeat-last-motion` &rarr; Repeat the last recorded motion (`Alt+.`)
- `:rotate-selection-contents-forward` &rarr; Cycle text contents forward without moving carets (`Alt+)`)
- `:rotate-selection-contents-backward` &rarr; Cycle text contents backward without moving carets (`Alt+(`)
- `:reverse-selection-contents` &rarr; Invert text contents among active carets / selections
- `:select-next-occurrence` / `:select-next` &rarr; Add cursor at next occurrence of selection / word (`add_selection_next`)
- `:select-prev-occurrence` / `:select-prev` &rarr; Add cursor at previous occurrence of selection / word (`add_selection_prev`)
- `:skip-next-occurrence` / `:skip-next` &rarr; Drop current primary selection and jump to next occurrence (`skip_selection_next`)
- `:skip-prev-occurrence` / `:skip-prev` &rarr; Drop current primary selection and jump to previous occurrence (`skip_selection_prev`)
- `:select-all-occurrences` / `:select-all-matches` &rarr; Select all occurrences of selection / word across buffer (`select_all_occurrences`)
- `:select-semantic-occurrences [file|function|class]` / `:select-semantic` &rarr; Place multi-carets strictly on actual semantic references (plus in-scope declaration), ignoring comments, strings, and shadowed variables (`select_semantic_occurrences`; unbound by default)
- `:select-semantic-in-function` / `:select-semantic-in-class` &rarr; Place multi-carets on semantic references restricted to the enclosing function (`select_semantic_occurrences_in_function`) or class (`select_semantic_occurrences_in_class`)
- `:yank-diagnostic` / `:yank-diag` &rarr; Copy error/warning under cursor to clipboard and active register
- `:reset-diff-change` / `:diffget` / `:diffg` / `:rollback-hunk` / `:revert-hunk` &rarr; Revert VCS hunk under cursor (`Vcs.RollbackChangedLines`, `space + v r`)
- `:hunk-preview` / `:vcs-preview-hunk` / `:preview-hunk` &rarr; Preview VCS hunk under cursor in a floating diff card (`space + v v`)
- `:stage-hunk` / `:vcs-stage-hunk` / `:unstage-hunk` &rarr; Stage or unstage VCS hunk under cursor in the Git index (`space + v a`)
- `:toggle-git-blame-line` / `:git-blame-line` &rarr; Toggle end-of-line ghost Git blame lens on the active line
- `:yank-blame-commit` / `:blame-yank` &rarr; Yank commit SHA and summary for the current line's Git blame
- `:reflow [width]` / `:reflow-paragraph [width]` &rarr; Hard-wrap selected lines or enclosing paragraph (preserving comment prefixes) to `text-width` or explicit `[width]`, or delegate to IDE `FillParagraph` when unset
- `:clear-register [reg]` &rarr; Clear specific named register or all registers (`HelixRegisterManager.clear`)
- `:copy-path` / `:copy-absolute-path` &rarr; Copy absolute file path to clipboard (`CopyAbsolutePath`)
- `:copy-relative-path` &rarr; Copy content root relative file path to clipboard (`CopyContentRootPath`)
- `:copy-reference` &rarr; Copy symbol reference / qualified name to clipboard (`CopyReferencePopup`)
- `:recent-locations` / `:locations` &rarr; Open recent visited and edited locations popup (`RecentLocations`, `space + B`)
- `:show-usages` / `:usages-popup` &rarr; Show symbol usages in floating popup (`ShowUsages`)
- `:maximize-view` / `:maximize-editor` &rarr; Maximize active split view or toggle full window (`MaximizeEditorInSplit`, `Ctrl+w m`)
- `:file-explorer-buffer` &rarr; Reveal active buffer file in project explorer tree (`SelectInProjectView`)
- `:extend-to-line-bounds` / `:extend_to_line_bounds` &rarr; Extend selection to whole line bounds (`X`)
- `:shrink-to-line-bounds` / `:shrink_to_line_bounds` &rarr; Shrink selection to line bounds excluding line breaks
  (`Alt+x`)
- `:record-macro` / `:macro-record` &rarr; Start or stop recording a modal Helix keystroke macro (`Q`, or IDE macro in legacy mode)
- `:replay-macro` / `:macro-play` &rarr; Replay the Helix macro from `@` (or `"<reg>q`), falling back to `PlaybackLastMacro` (`q`)
- `:macros` / `:macro` &rarr; Open interactive macros picker popup to preview, filter, run, or copy recorded Helix/IDE macros as TOML `@macro` bindings (`Alt+C` / `Ctrl+Shift+C`)
- `:add-caret-word` / `:goto-subword` / `:add-caret-subword` / `:add-caret-line-start` / `:add-caret-line-end` &rarr; Jump or drop sticky multi-carets across words, CamelCase/snake_case subwords, line starts, or line ends (press `Tab` / `Shift+Tab` inside `gw`/`gW` to cycle target modes)
- `:sort` / `:sort -r` / `:sort -n` / `:sort -rn` &rarr; Sort selection contents across carets in multi-caret mode, or sort selected lines / whole buffer alphabetically or numerically
- `:rsort` &rarr; Sort selections in reverse order (alias for `:sort -r`)
- `:sort-lines` / `:sort-lines -r` / `:sort-lines -n` / `:sort-lines -rn` &rarr; Sort selected lines or whole buffer alphabetically or numerically (even when multiple carets are active)
- `:case-camel` / `:case-snake` / `:case-kebab` / `:case-pascal` / `:case-screaming` &rarr; Zero-fork identifier case conversion across all active selections or identifiers under carets (`camelCase`, `snake_case`, `kebab-case`, `PascalCase`, `SCREAMING_SNAKE_CASE`)
- `:cycle-quotes` / `:toggle-quotes` &rarr; Cycle innermost enclosing quotes (`'` &rarr; `"` &rarr; `` ` ``) across all carets in one undoable edit (`mq`)
- `:cycle-brackets` / `:toggle-brackets` &rarr; Cycle innermost enclosing brackets (`()` &rarr; `[]` &rarr; `{}`) across all carets in one undoable edit (`mb`)
- `:seq [start] [step]` &rarr; Insert or replace an incrementing/decrementing numeric sequence across all carets (supports zero-padding like `:seq 01`, default `1 1`)
- `:alpha [start] [step]` &rarr; Insert or replace a bijective alphabetic sequence (`a, b, c...` / `A, B, C...`) across all carets
- `:uuid [--upper|-u] [--compact|-c]` &rarr; Insert or replace a fresh random UUID v4 at every caret
- `:unique` / `:uniq` &rarr; Keep only the first caret per unique text in multi-caret mode, or deduplicate lines in single-caret / whole-buffer mode
- `:unique-lines` &rarr; Deduplicate selected lines (or whole buffer) preserving first occurrence order
- `:keep-every <N> [offset]` &rarr; Keep every Nth caret in document order (0-based, e.g. `:keep-every 2` keeps `0, 2, 4…`; `:keep-every 2 1` keeps `1, 3, 5…`), preserving or promoting the nearest primary caret
- `:drop-every <N> [offset]` &rarr; Drop every Nth caret in document order (inverse of `:keep-every`), aborting safely if all carets would be removed
- `:reverse` / `:rev` &rarr; Reverse text across carets in multi-caret mode, characters in a single-line selection, or line order in multi-line / whole-buffer mode
- `:reverse-lines` &rarr; Reverse selected lines (or whole buffer) line order
- `:paste-cycle [reg]` / `:paste-cycle-before [reg]` &rarr; Paste after/before carets cycling through multi-caret register pieces (`pieces[i % size]`), leaving `p` / `P` stock-Helix-compatible
- `:replace-cycle [reg]` &rarr; Replace active selections cycling through multi-caret register pieces (`pieces[i % size]`), leaving `R` stock-Helix-compatible
- `:pipe [cmd]` &rarr; Pipe each selection into external shell command and replace with stdout (`|`)
- `:pipe-to [cmd]` &rarr; Pipe each selection into external shell command ignoring stdout (`Alt+|`)
- `:insert-output [cmd]` &rarr; Execute shell command and insert stdout before selections (`!`)
- `:append-output [cmd]` &rarr; Execute shell command and insert stdout after selections (`Alt+!`)
- `:keep-pipe [cmd]` &rarr; Filter selections through shell command exit code (`$`)
- `:sh [cmd]` / `:run-shell-command [cmd]` / `:! [cmd]` &rarr; Run shell command asynchronously or toggle terminal
  (`ActivateTerminalToolWindow`)
- `:terminal` &rarr; Open / toggle IntelliJ's built-in terminal tool window
- `:cd [path]` / `:pwd` &rarr; Change or display current working directory (supports `~`, `-`, relative paths)
- `:dap-toggle-breakpoint` / `:breakpoint` &rarr; Toggle breakpoint on current line (`space + G b`)
- `:dap-continue` / `:continue` / `:resume` &rarr; Resume program execution (`space + G c`)
- `:dap-step-in` / `:step-in` &rarr; Step into function (`space + G s`)
- `:dap-next` / `:step-over` / `:next` &rarr; Step over next statement (`space + G n`)
- `:dap-step-out` / `:step-out` &rarr; Step out of current stack frame (`space + G o`)
- `:dap-terminate` / `:stop` &rarr; Terminate active debug session (`space + G t`)
- `:dap-restart` / `:restart` &rarr; Restart active debug configuration (`space + G r`)
- `:dap-pause` / `:pause` &rarr; Pause program execution (`space + G p`)
- `:dap-launch` / `:debug` &rarr; Launch active debug target (`space + G l`)
- `:dap-variables` / `:variables` &rarr; Focus debug panel & variables (`space + G v`)
- `:dap-evaluate` / `:eval` &rarr; Evaluate expression popup (`space + G k`)
- `:dap-edit-condition` &rarr; Edit breakpoint condition and log (`space + G e`)
- `:dap-view-breakpoints` / `:breakpoints` &rarr; View all breakpoints manager (`space + G B`)
- `:signature-help` / `:param-info` &rarr; Show signature help / parameter info (`Ctrl+p`)
- `:run` / `:run-context` &rarr; Run context configuration or file (`RunClass`)
- `:run-target` &rarr; Run active configuration (`Run`)
- `:rerun` &rarr; Rerun last run or test execution (`Rerun`)
- `:build` / `:make` / `:compile` &rarr; Build project / compile dirty files (`CompileDirty`)
- `:stop` / `:terminate` / `:kill` &rarr; Stop running or debugging process (`Stop`)
- `:blame` / `:annotate` / `:git-blame` &rarr; Toggle Git blame annotations (`Annotate`)
- `:diff` / `:show-diff` / `:git-diff` &rarr; Compare file with repository version (`Compare.SameVersion`)
- `:commit` / `:git-commit` &rarr; Open Git commit dialog or tool window (`CheckinProject`)
- `:push` / `:git-push` &rarr; Push commits to remote repository (`Vcs.Push`)
- `:pull` / `:git-pull` / `:update-project` &rarr; Update project / pull from remote (`Vcs.UpdateProject`)
- `:vcs-log` / `:git-log` &rarr; Show VCS / Git log (`Vcs.Show.Log`)
- `:branches` / `:git-branches` &rarr; Open Git branches popup (`Git.Branches`)
- `:file-history` / `:history` / `:git-history` &rarr; Show Git/VCS file history (`Vcs.ShowTabbedFileHistory`, `space + v h`)
- `:stash` / `:git-stash` &rarr; Open Git stash dialog (`Git.Stash`, `space + v s`)
- `:unstash` / `:git-unstash` &rarr; Open Git unstash dialog (`Git.Unstash`, `space + v u`)
- `:goto-implementation` / `:implementation` &rarr; Jump to implementation (`GotoImplementation`, `gi`)
- `:goto-type-definition` / `:type-definition` &rarr; Jump to type definition (`GotoTypeDeclaration`, `gy`)
- `:goto-reference` / `:references` &rarr; Find symbol references / usages (`FindUsages`, `gr`)
- `:goto-super` / `:super` &rarr; Navigate to super method or class (`GotoSuperMethod`)
- `:call-hierarchy` &rarr; Open Call Hierarchy tool window (`CallHierarchy`)
- `:type-hierarchy` &rarr; Open Type Hierarchy tool window (`TypeHierarchy`)
- `:file-structure` / `:structure` &rarr; Document structure outline picker (`FileStructurePopup`, `space + s`)
- `:extract-variable` / `:extract-var` &rarr; Refactor extract variable (`IntroduceVariable`)
- `:extract-method` &rarr; Refactor extract method (`ExtractMethod`)
- `:inline` &rarr; Refactor inline variable or method (`Inline`)
- `:change-signature` &rarr; Refactor change method signature (`ChangeSignature`)
- `:generate` / `:gen` &rarr; Generate code (constructors, getters, setters) (`Generate`)
- `:replace-in-path` / `:replace-in-files` &rarr; Find and replace in project files (`ReplaceInPath`)
- `:harpoon` / `:pins` / `:quick-slots` &rarr; Open Harpoon quick slots floating card UI (`space + H H`)
- `:pin [1-5]` / `:harpoon-add` &rarr; Pin current file to Harpoon slot N or next available (`space + H a`)
- `:unpin [1-5]` / `:harpoon-delete` &rarr; Clear Harpoon quick slot N (`space + H d 1..5`)
- `:bookmarks` / `:show-bookmarks` &rarr; Open IntelliJ Bookmarks list (`ShowBookmarks`)
- `:bookmark-toggle` &rarr; Toggle IntelliJ bookmark on current line (`ToggleBookmark`)
- `:bookmark-mnemonic` &rarr; Toggle IntelliJ bookmark with mnemonic (`ToggleBookmarkWithMnemonic`)
- `:config-reload` / `:reload-config` &rarr; Reload keymap bindings from `intellij.toml` or `config.toml` (both global and project-local)
- `:config-open` &rarr; Open active `intellij.toml` (or custom config) in editor (creates starter template if missing)
- `:config-open-project` / `:config-open-workspace` &rarr; Open or create project-local `.helix/intellij.toml` in editor
- `:log-open` / `:show-log` &rarr; Open IDE log file in editor (`ShowLog`)

#### Search & Selection UI Modes

Helix Keymap supports two switchable search and regex prompt styles:

1. **Stock Helix Mode (Default)**: Single-line prompt bar docked at the bottom of the active editor (`search: `,
   `rsearch: `, `select: `, `split: `, `keep: `, `remove: `, `pipe: `, `insert-output: `, `append-output: `,
   `keep-pipe: `, `pipe-to: `). Matches and selections update live in the editor buffer as you type for search/regex
   modes, while shell operations execute safely upon pressing <kbd>Enter</kbd>. Pressing <kbd>↑</kbd> / <kbd>↓</kbd>
   (or <kbd>Ctrl+p</kbd> / <kbd>Ctrl+n</kbd>) navigates through the category history ring (search, regex, and shell).
   Pressing <kbd>Esc</kbd> (or <kbd>Backspace</kbd> on empty query) cancels and reverts all carets and selections to
   their pre-search snapshot.

2. **Popup Dialog Mode**: Centered floating dialog window with match counter badge, useful for users preferring a
   separate floating modal window.

- In IntelliJ Settings: **Preferences / Settings &rarr; Tools &rarr; Helix Keymap**
- In the `:` Command Picker: `:set-option search-ui inline|popup`, `:toggle-search-ui`, or `:toggle search-ui`

#### Settings & Visual Keymap Explorer

Configure Helix Keymap preferences under **Preferences / Settings &rarr; Tools &rarr; Helix Keymap**:

##### Parent Page: Helix Keymap
Organized into 3 dedicated tabs for core editor preferences:

- **Tab 1: General & Scope**:
  - **Master Enable**: Toggle Helix modal editing across the IDE.
  - **Editor Environments**: Configure active scopes for Main text editors, Diff and merge viewers, Read-only viewers and diff
    left/base panes (navigation, selection, and yanking only), Consoles, Commit messages, AI prompts, and Other editors.
  - **System Clipboard**: Toggle synchronization of system clipboard with the default `"` register.
  - **Reset to Normal Mode on Tab Switch** *(default: enabled)*: Ensures each tab starts in Normal mode with a block 
    cursor.

- **Tab 2: Appearance & UI**:
  - **Color Theme & Mode Colors**: Choose between **Sync with IDE** (default — automatically adapts dark overlays to your
    active IntelliJ dark theme and keeps the crisp cool-tinted palette on light themes), **Dark (Neutral Charcoal)**
    (elevated neutral charcoal & soft blue palette), **Dark (Classic Indigo)** (original deep-indigo palette — select this
    if you want to keep the previous dark overlay colors), or **Light** for all Helix overlays.
    Independently toggle mode-colored status pills (`color-modes = true`) and mode cursor tinting (`cursor-tint = true`).
  - **Per-Mode Cursor Shapes (`cursor-shape`)**: Configure caret shapes individually for Normal, Insert, and Select modes
    (**Block**, **Bar**, **Underline**, **Hidden**). Mode changes dynamically update caret visual attributes across
    single and multi-caret selections. Includes **Align block cursor on last selected character (Helix style)** (enabled
    by default) so `block` and `underline` cursors sit on the last character inside forward selections (matching Helix,
    with IDE blink sync); uncheck to restore IntelliJ's default placement.
  - **Gutter Line Numbers (`line-number`)**: Choose between **Use IDE Default**, **Absolute**, **Relative** (Helix default:
    actual line number on cursor line, relative distance on others), **Hybrid**, **Pure Relative** (0 on cursor line),
    and **Smart** (relative in Normal/Select mode, automatic absolute fallback in Insert mode). Also toggled via
    `:toggle-relative-line-numbers` (`:rnu`), `:toggle-option line-number relative absolute`, or `:set line-number ...`.
  - **Which-Key Chord Menus**: Enable or disable Which-Key chord popups, choose hint display style (Helix command names
    vs IntelliJ Action IDs), and configure column layout (3 columns compact vs 2 columns classic).
  - **Settings Lock & Provenance Notices**: Any setting overridden by active TOML configuration is locked (disabled) with
    an inline explanation badge (`Set by intellij.toml: <key> = <val> · Open file`) linking directly to the line in your 
    TOML file.

- **Tab 3: Behavior & Navigation**:
  - **Line Navigation (Vertical Movement)** *(default: Stock Helix)*: Toggle between **Stock Helix** (`j`/`k` move
    visual screen lines, `gj`/`gk` jump physical document lines) and **Vim Standard** (`j`/`k` move physical lines,
    `gj`/`gk` move visual lines). Also toggled via `:toggle-line-nav`.
  - **Escape Key Behavior (`escape-mode`)** *(default: Stock Helix)*: Choose how `Escape` behaves in `Normal` mode:
    - **Stock Helix** *(default)*: Enters `Normal` mode preserving selections and multiple carets (use `;` and `,` to clear them manually).
    - **Progressive (Vim-style)**: First `Escape` collapses active selections; a subsequent `Escape` drops extra carets.
    - **Collapse & Keep Primary**: A single `Escape` collapses active selections and drops extra carets together.
    *(Overridable via `[editor] escape-mode`, `:set-option escape-mode <val>`, or custom `[keys.*] esc` bindings in TOML.)*
  - **Macro Recording (`Q` / `q`)** *(default: Helix Keystroke Macros)*: Choose whether `Q` / `q` record modal Helix
    keystrokes into `@` / `"a`–`"z` registers (with `PlaybackLastMacro` fallback when empty) or delegate directly to
    IntelliJ's legacy `StartStopMacroRecording` / `PlaybackLastMacro` (`ActionMacro`s remain runnable via `:macros`).
  - **Search & Selection Prompt UI**: Toggle between Stock Helix inline bottom bar and Popup dialog.
  - **Search Options (`search.smart-case`, `search.wrap-around`)**: Configure case sensitivity (Smart-Case compiles 
    case-insensitively when lowercase, strictly when uppercase) and search wrap-around boundary behavior.
  - **Prompt History Capacity**: Set maximum remembered prompt history entries per category (10–500, default: 100).
  - **Scratch Window Splits** *(default: Interactive)*: Configure whether `<C-w>ns` / `<C-w>nv` prompts for file
    language (`NewScratchFile`) or opens an instant plain-text buffer (`NewScratchBuffer`).
  - **Jump List Capacity**: Set maximum recorded jump entries (10–1000).
  - **Yank History & Paste Cycling**: Set yank history capacity (10–200, default: 50), optionally record
    non-black-hole deletes/changes (`d`/`c`) into the history ring, toggle exclusion of sensitive files (`.env`,
    private keys, credentials) and secret patterns (default: on), toggle local persistence across IDE restarts
    (default: off; never synced via Settings Sync), and toggle post-paste cycling (`Ctrl+p` / `Ctrl+n` after
    `p`/`P`/`R`/`space + p/P/R`).

##### Sub-Page 1: Keybindings (Visual Keymap Explorer & Editor)
Dedicated full-screen configurable under **Helix Keymap &rarr; Keybindings** featuring two tabs:
1. **Keymap Browser**:
   - **Visual Editing Actions**: Add, edit, reset, or disable shortcuts via dialogs with non-destructive TOML persistence.
   - **Mode Selector & Prefix Filter**: Filter table to Normal/Select/Insert modes and specific chord families (`Space`,
     `Goto`, `View`, `Match`, `Window`, `Bracket`, or `Single Keys`).
   - **Live Search & Find by Keystroke**: Real-time filtering and physical keystroke recorder button.
   - **Trie Conflict & Shadowing Warnings**: Automatic trie analysis flags shadowed chords with `⚠` and diagnostic
     warnings.
   - **Provenance Badges**: Displays each binding's source (`[Default]`, `[Custom: Project]`, `[Custom: intellij.toml]`, `[Custom: config.toml]`, or `[Disabled]`).
2. **Ctrl Keys**:
   - Manage OS-level keystroke ownership (`Helix` vs `IDE`) for built-in Helix `Ctrl` shortcuts in Normal and Insert modes.

##### Sub-Page 2: Configuration (TOML)
Dedicated configurable under **Helix Keymap &rarr; Configuration (TOML)**:
- Configure custom file paths (`intellij.toml` / `config.toml`) with file chooser.
- **CLI config.toml Fallback Policy**: Control how `~/.config/helix/config.toml` is handled when `intellij.toml` is 
  absent:
  - **Keymaps Only (Default)**: Inherits custom keybindings without applying `[editor]` options, preventing CLI dotfiles
    from overriding IntelliJ settings or locking GUI controls.
  - **Full**: Inherits both keybindings and `[editor]` options from `config.toml`.
  - **Disabled**: Completely disables auto-reading `config.toml` (only uses `intellij.toml` or custom path).
- Inspect live diagnostics: active binding count, syntax error reporting, and CLI compatibility warnings.
- **Active Editor Overrides**: Live table displaying all options overridden from TOML, active value, source file:line, 
  and status (`Applied`, `Not applicable`, `Unsupported`, `Invalid`, or `Ignored`). Double-clicking any row navigates 
  directly to that line in your config file.
- Quick actions: **Open in Editor**, **Reload Keymap**, and **Reset to Default**.

#### Keymap Customization (`intellij.toml` / `config.toml`)

Helix Keymap supports authentic Helix-style key rebinding with safe separation between IntelliJ and terminal Helix:

- **Project-Local Overrides (`<projectRoot>/.helix/intellij.toml`)**: Automatically loads and overlays on top of global
  configuration for the active project. Bind repository-specific Gradle/Maven tasks, project `:action` targets, or custom
  `rulers` and `soft-wrap` settings without polluting your global config. Isolated per project window.
- **Primary IDE Target (`~/.config/helix/intellij.toml`)**: Dedicated to IntelliJ Helix. It protects your CLI Helix setup
  from parse errors while allowing you to freely bind native IntelliJ actions via `:action <ActionId>`.
- **CLI Fallback (`~/.config/helix/config.toml`)**: If `intellij.toml` does not exist, the plugin reads standard
  keybindings from your terminal `config.toml` according to your chosen **CLI config.toml Fallback Policy** (defaults 
  to Keymaps Only).
- **Custom Path**: Configurable under **Settings &rarr; Tools &rarr; Helix Keymap**. If pointed to `config.toml`,
  a safety warning alerts you that `:action` bindings may affect CLI Helix.

Run `:config-open` to open/initialize your global configuration, or `:config-open-project` (`:config-open-workspace`) to open/initialize `<projectRoot>/.helix/intellij.toml`.
Any changes saved to global or project-local config files (inside IntelliJ or externally) are **automatically reloaded live** by the 
built-in VFS file watcher (you can also force a reload at any time via `:config-reload`):

```toml
# ~/.config/helix/intellij.toml

[keys.normal]
"C-s" = ":w"
"X" = "extend_line"
"C-d" = ["half_page_down", "align_view_center"]
"backspace" = "no_op"
# Optional: customize Escape per mode (e.g. collapse and drop extra carets)
# esc = ["collapse_selection", "keep_primary_selection"]
F13 = "jump_view_left"
S-F13 = "jump_view_right"

# Chords and nested prefixes (table, dotted key, or shorthand section syntax)
[keys.space] # shorthand for [keys.normal.space]
t = ":action ActivateTerminalToolWindow"
"g"."l" = ":action Vcs.Show.Log"

[keys.goto] # shorthand for [keys.normal.goto]
D = "goto_type_definition"

[keys.insert]
"C-h" = "delete_char_backward"

[keys.select]
"%" = "match_brackets"
# esc = ["normal_mode", "collapse_selection"]

# Inline keystroke macro syntax (@...)
"C-x" = "@miw"

# Deep multi-level sub-keymaps (e.g. select next/previous enclosing delimiter)
[keys.normal.m.n]
"\"" = "@f\"lmi\""
"(" = "@f(lmi("

[keys.normal.m.p]
"\"" = "@F\"hmi\""
"(" = "@F(lmi("
```

- **Canonical Commands**: Supports canonical Helix command names (e.g. `move_line_down`, `half_page_down`,
  `file_picker`, `wclose`, `goto_prev_diag`, `surround_add`, `delete_char_backward`, `normal_mode`, etc.).
- **Inline Keystroke Macros (`@...`)**: Replay arbitrary sequences of normal-mode keystrokes and text objects using
  standard Helix macro playback syntax (e.g. `"\"" = "@f\"lmi\""` or `C-x = "@miw<A-o>"`). Supports angle-bracket
  special keys such as `<ret>`, `<esc>`, `<space>`, `<tab>`, `<backspace>`, `<lt>`, `<gt>`, arrow keys, and modifier 
  chords.
- **Deep Sub-Keymaps**: Define multi-level sub-keymaps such as `[keys.normal.m.n]` or `[keys.normal.m.p]` to
  seamlessly extend chord trees (e.g. jumping to and selecting the inner contents of surrounding delimiters).
- **Macro Lists**: Bind arrays of commands that execute in order (e.g., `["half_page_down", "align_view_center"]`).
- **Direct IntelliJ Actions**: Execute native JetBrains actions using the `:action <ActionId>` syntax.
- **Custom `Ctrl` Chords, Function Keys (`F1`–`F24`) & Modifiers**: Bind custom `Ctrl` shortcuts (`C-j`, `C-k`, `C-/`,
  `C-S-*`), multi-stroke `Ctrl` chords (`C-j C-k`, `space C-s`), standalone function keys, and modifier chords (`F1`–`F24`,
  `S-F13`, `C-F13`, `A-F12`, `C-S-F13`) in Normal, Select, and Insert modes without blocking native unmapped IDE shortcuts
  (respecting explicit **IDE** overrides in **Ctrl Keys**).
- **Unbinding / No-op**: Map keys to `"no_op"` to disable unwanted default keybindings.
- **Config Diagnostics**: Live validation in settings alerts you to unrecognized commands, missing files, or syntax 
  issues.
- **Dynamic Which-Key**: Custom bindings and chord overlays automatically reflect in Which-Key hint menus.

#### Editor Configuration (`[editor]`)

Helix Keymap supports authentic `[editor]` configuration tables in `intellij.toml` and fallback `config.toml`. Options
defined in `[editor]` apply directly to IntelliJ editor windows and Helix runtime settings:

```toml
# ~/.config/helix/intellij.toml

[editor]
line-number = "relative"             # "absolute", "relative", "hybrid", "pure-relative", "smart", "off"
escape-mode = "helix"                # "helix", "progressive", "collapse-and-keep-primary"
scrolloff = 8                        # Vertical scroll offset lines
cursorline = true                    # Highlight current caret row
cursorcolumn = false                 # Highlight current caret column
color-modes = true                   # Color-code status bar pill by mode
cursor-tint = true                   # Tint cursor color to mode color
rulers = [80, 120]                   # Column guides (soft margins)
text-width = 100                     # Right margin & default :reflow wrap width
insert-final-newline = true          # Ensure non-empty files end with \n on save
trim-trailing-whitespace = true      # Strip trailing spaces/tabs on save
bufferline = "multiple"              # "never", "always", "multiple" (auto-hide when <= 1 tab)
jump-label-alphabet = "jfkdlsaurieowpqnvmcxz"

[editor.cursor-shape]
normal = "block"                     # "block", "bar", "underline", "hidden"
insert = "bar"
select = "underline"

[editor.search]
smart-case = true                    # Case-insensitive when lowercase, sensitive when uppercase
wrap-around = true                   # Wrap search around buffer boundaries

[editor.soft-wrap]
enable = true

[editor.whitespace]
render = "all"                       # "none", "all"

[editor.indent-guides]
render = true
```

##### Supported Options Mapping

| Helix `[editor]` key       | Target in IntelliJ / plugin           | Description                                                                                              |
|----------------------------|---------------------------------------|----------------------------------------------------------------------------------------------------------|
| `line-number`              | `HelixLineNumberMode`                 | Gutter numbering: `"absolute"`, `"relative"` (hybrid), `"hybrid"`, `"pure-relative"`, `"smart"`, `"off"` |
| `escape-mode`              | `HelixEscapeMode`                     | Escape behavior in Normal mode: `"helix"` (default), `"progressive"`, `"collapse-and-keep-primary"`      |
| `scrolloff`                | `EditorSettings.verticalScrollOffset` | Minimal number of visible lines above and below cursor                                                   |
| `cursorline`               | `EditorSettings.isCaretRowShown`      | Highlight current line                                                                                   |
| `cursorcolumn`             | `HelixCursorColumnHighlighter`        | Highlight current caret column vertically                                                                |
| `rulers`                   | `EditorSettings.setSoftMargins`       | List of soft margin column rulers (e.g. `[80, 120]`)                                                     |
| `text-width`               | `EditorSettings.setRightMargin`       | Right margin column and target wrap width for `:reflow`                                                  |
| `insert-final-newline`     | Save hook (`HelixSaveListener`)       | Ensure non-empty saved files end with a trailing newline without changing IDE settings                   |
| `trim-trailing-whitespace` | Save hook (`HelixSaveListener`)       | Strip trailing spaces and tabs from every line on save without changing IDE settings                     |
| `color-modes`              | Status bar mode pill                  | Mode pill rendered in mode colors (Indigo/Cyan, Green, Purple)                                           |
| `cursor-tint`              | Dynamic caret color                   | Editor caret color matches current mode                                                                  |
| `git-blame-line`           | End-of-line ghost blame inlay         | Opt-in (`false` default) subtle `Author • 3d ago • msg` lens on active line                              |
| `cursor-shape.normal`      | `CaretVisualAttributes.Shape`         | Caret shape in Normal mode (`block`, `bar`, `underline`, `hidden`)                                       |
| `cursor-shape.insert`      | `CaretVisualAttributes.Shape`         | Caret shape in Insert mode (`block`, `bar`, `underline`, `hidden`)                                       |
| `cursor-shape.select`      | `CaretVisualAttributes.Shape`         | Caret shape in Select mode (`block`, `bar`, `underline`, `hidden`)                                       |
| `search.smart-case`        | `HelixSearchManager`                  | Case-insensitive unless query contains uppercase characters                                              |
| `search.wrap-around`       | `HelixSearchManager`                  | Wrap around buffer boundaries during search                                                              |
| `soft-wrap.enable`         | `EditorSettings.isUseSoftWraps`       | Enable soft wrapping                                                                                     |
| `whitespace.render`        | `EditorSettings.isWhitespacesShown`   | Render whitespace characters (`"all"`, `"none"`)                                                         |
| `indent-guides.render`     | `EditorSettings.isIndentGuidesShown`  | Show indentation guide lines                                                                             |
| `jump-label-alphabet`      | `HelixJumpToWord`                     | Custom character sequence for `gw` word jump badges                                                      |
| `bufferline`               | `UISettings.editorTabPlacement`       | Editor tab display (`"never"`, `"always"`, `"multiple"` to hide tabs when `<= 1` tab is open)            |

##### Non-Destructive Precedence Hierarchy

Settings follow a layered, non-destructive precedence model:

```
:set-option (session only)  ›  Project TOML (.helix/)  ›  Global TOML  ›  Settings UI (persisted)  ›  built-in default
```

1. **Session Options (`:set-option <key> <val>`)**: Active for the current IDE session only. Wins over TOML configuration.
2. **Project TOML Configuration (`<projectRoot>/.helix/intellij.toml`)**: Repository-scoped `[editor]` overrides on top of global TOML without leaking to other open projects.
3. **Global TOML Configuration (`~/.config/helix/intellij.toml`)**: Sits cleanly on top of Settings UI values without altering persisted XML 
   configuration. Removing an option from TOML restores the saved Settings UI value on the next reload.
4. **Settings UI**: Persisted values configured in IDE Preferences / Settings.
5. **Built-in Defaults**: Fallback defaults if no overrides are present.

When a setting is overridden by TOML, the corresponding Settings UI control is disabled with an explanatory notice badge 
(`Set by intellij.toml: <key> = <val> · Open file`) linking directly to the line in your configuration file.

---

## Installation

### From Pre-built Plugin Package

1. Build the distribution or download the `.zip` from `build/distributions/t68k-intellij-helix-x.y.z.zip`.
2. In IntelliJ IDEA, open **Settings / Preferences** (`Cmd+,` on macOS, `Ctrl+Alt+S` on Linux/Windows).
3. Navigate to **Plugins**.
4. Click the gear icon (⚙️) at the top-right and select **Install Plugin from Disk...**.
5. Select `t68k-intellij-helix-x.y.z.zip` and restart the IDE.

---

## Building from Source

### Prerequisites

- JDK 17 or 21+ (e.g., OpenJDK 21/24)
- Gradle 9.x (Gradle wrapper included)

### Build Distribution

```bash
./gradlew buildPlugin
```

The installable `.zip` will be produced at:

```
build/distributions/t68k-intellij-helix-x.y.z.zip
```

### Run Unit Tests

```bash
./gradlew test
```

### Run in Sandbox IDE

To launch an isolated instance of IntelliJ IDEA with the plugin enabled:

```bash
./gradlew runIde
```

---

## Project Structure

```
t68k-intellij-helix/
├── build.gradle.kts          # IntelliJ Platform Gradle Plugin 2.x build configuration
├── settings.gradle.kts
├── gradle.properties
├── CHANGELOG.md              # Version and release history
├── src/
│   ├── main/
│   │   ├── kotlin/jp/titze/intellij/helix/
│   │   │   ├── action/       # Deletion, yanking, pasting, IntelliJ ActionManager delegation
│   │   │   ├── command/      # Lightweight : command palette popup & registry
│   │   │   ├── editor/       # Interceptors, eligibility, lifecycle & shared action base
│   │   │   ├── jumplist/     # Jumplist service & navigation
│   │   │   ├── keymap/       # Sequence dispatching engine, Which-Key & Ctrl shortcut policy
│   │   │   ├── macro/        # Recorded action macro models & playback manager
│   │   │   ├── motion/       # Word, line, and buffer motions with active selection semantics
│   │   │   ├── register/     # Named, clipboard, and special registers
│   │   │   ├── settings/     # Configuration panel, activation scopes & Ctrl key handling
│   │   │   ├── shell/        # External process execution & pipe filtering
│   │   │   ├── state/        # HelixMode (Normal, Insert, Select), state manager & cursor logic
│   │   │   └── ui/           # Status bar mode widget, Which-Key popups & prompt bars
│   │   └── resources/
│   │       ├── META-INF/
│   │       │   ├── pluginIcon.svg
│   │       │   └── plugin.xml
│   │       └── messages/
│   │           └── HelixBundle.properties
│   └── test/
│       └── kotlin/jp/titze/intellij/helix/
│           ├── HelixEditingActionsTest.kt     # Tests for modal editing, insert, delete, and change actions
│           ├── HelixMotionsTest.kt            # Tests for word, line, count, page, find, and view motions
│           ├── HelixSelectionTest.kt          # Tests for multi-caret, surround, and text objects
│           ├── HelixSearchAndRegexTest.kt     # Tests for regex substitution and search navigation
│           ├── HelixCodeNavigationTest.kt     # Tests for AST and code navigation
│           ├── HelixUiPopupsTest.kt           # Tests for popups and menus
│           ├── HelixShellActionsTest.kt       # Tests for shell execution and piping
│           └── settings/
│               ├── HelixKeymapBrowserTest.kt  # Tests for visual keymap explorer and tabbed settings
│               └── HelixSettingsTest.kt       # Tests for plugin settings, scope, and shortcut policies
└── README.md
```

---

## Development & Contributing

This simple extension was written out of personal need for a non-frills, feature complete and somewhat cool
looking Helix binding IntelliJ IDEA extension.

Pull requests, bug reports, and suggestions are always welcome!

---

## License

[MIT](LICENSE) © [Thorsten Titze](https://github.com/Toshi68k)
