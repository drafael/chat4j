# Using installed agents

Use **Chat** for a provider-backed conversation. Use **Agentic** to give a task to a locally installed coding agent. Chat4J supplies the editor, transcript and permission controls. The agent chooses its default model and manages sign-in, project instructions, tools, skills and MCP servers.

**Choose a workspace you trust.** The folder is the process's working directory, not a sandbox. The agent can run commands, contact external services and change files according to its own configuration. Pi can run tools without asking. Other agents may also have preauthorized tools. Check the agent's permissions before sending a task.

## Start a task

1. Install and sign in to the agent separately. Confirm it works in a terminal under the same OS account. Chat4J does not install agents or share its provider credentials with them.
2. Open **Settings → Agents**. Select the agent and check the executable path. Use **Choose executable…** if the launcher isn't on the app's PATH. Use a trusted launcher outside the workspace. Windows requires a directly executable `.exe`, not a `.cmd` or `.bat` shim.
3. Select **Refresh**. **Found (unverified)** means Chat4J located a launcher, not that the agent is compatible or signed in. Scanning does not run it.
4. Start a new chat. Select **Agentic** in the title bar, choose the agent and select **Choose workspace**. The switch appears only when Chat4J finds a supported launcher. No Chat4J provider is required.
5. Enter a text task and send it. Chat4J initializes the agent before accepting the draft. It saves the message and binds the agent session before sending the task. Remove attachments and Chat skills before switching modes.

Press **⌘P** on macOS or **Ctrl+P** on Windows and Linux to open the command center. In Agentic, use **Choose workspace** or **Switch agent** if another agent is available. Switch to Chat to use prompt templates or select a model.

**⌘/** or **Ctrl+/** opens the agent picker in Agentic and the model picker in Chat. In Agentic, typing `/` in the editor leaves the text in your draft instead of opening Chat4J’s skills menu.

These integrations are experimental. CLI versions, authentication and permission behavior vary.

| Agent | Launch route |
| --- | --- |
| OpenCode | `opencode acp` |
| GitHub Copilot CLI | `copilot --acp --stdio` |
| Gemini CLI | `gemini --acp` |
| Pi | `pi --mode rpc` |
| Codex | `codex app-server --listen stdio://` |
| Claude Code | Separately installed `claude-agent-acp` adapter. The `claude` CLI alone does not enable this route. |

Chat4J passes a limited environment that includes PATH, user directories, locale and temporary directories. A CLI that depends on a shell-only API key may need a different sign-in method. Chat4J's [legacy MCP settings](mcp.md) and prompt addendum do not apply.

## Review activity and permissions

Expand an activity to inspect details the agent reported, such as command output, a patch or Pi Code Mode operations. Chat4J displays script text without running it. A failed child operation can appear inside a completed task.

For a supported permission request, review the operation in the separate permission panel. Choose **Allow once** or **Deny**. Text in the transcript cannot grant access. Chat4J declines requests it cannot present safely. Switching conversations dismisses a pending request.

**Stop** requests cancellation. It does not undo changes. If a task stops or the agent disconnects, inspect the workspace before asking the agent to retry. Chat4J does not automatically resubmit the prompt.

## Reopen a conversation

Select the conversation in the sidebar. Reading history does not launch the agent. The next task uses the same session if the agent supports resuming it. Chat4J sends only the new text, not the local transcript. It does not switch agents if resumption fails.

- If the launcher is missing, check **Settings → Agents** and refresh. If a folder is offline, restore it and refresh.
- If the agent can't resume the session, start a new conversation. Changing the agent, workspace or mode after a saved message also starts a separate conversation. Resolve any unsent draft first.
- To return to Chat even when no agents are available, select **New chat**.
- Conversations from the built-in Java Agent Mode remain readable with their original history. They are not assigned to an installed agent. Agentic conversations do not support editing or regenerating earlier turns.

Chat4J saves your messages, assistant prose, workspace, agent and session identifiers, and activity summaries. Detailed tool previews are not saved in activity history. The assistant may still quote sensitive data in its replies. The agent manages its own history independently. Deleting a conversation in Chat4J does not delete that history.
