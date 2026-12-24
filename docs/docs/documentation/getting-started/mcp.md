# MCP and OAuth

Mealie includes an optional Model Context Protocol (MCP) server with OAuth authorization.
Compatible AI clients can access recipes, meal plans, shopping lists, and household inventory through Mealie.

## Why OAuth matters

OAuth lets you approve access with your Mealie account and choose which permissions a client receives.
You can change permissions or revoke a connection without a new API token for every client.
Each connection belongs to one user and household.

Remote connectors let desktop clients, such as ChatGPT and Dot, access Mealie through HTTPS.
The client must support remote MCP and the OAuth flow that Mealie provides.
For example, you can ask a client to find recipes and add items to your household shopping list.

You do not need a local Claude Code or Codex process, an MCP bridge, or a separate identity provider.
Mealie serves the MCP tools in its existing backend process.
Your AI client or provider supplies the model; Mealie does not run a local model.
Client subscriptions, model costs, and connector availability remain subject to the client's requirements.

## Enable MCP

1. Set `BASE_URL` to your public HTTPS Mealie URL.
2. Sign in as an administrator.
3. Open **Site Settings** and enable MCP.
4. Copy the MCP URL from that page.

The URL normally has the form `https://mealie.example.com/mcp`.
MCP starts disabled. Production instances require HTTPS.
Local development and tests can use an HTTP loopback address.
The client must be able to reach your Mealie server.
Allow OAuth discovery and `/oauth` requests through your reverse proxy, as well as `/mcp` requests.

## Use Ask AI with ACP

The Docker image includes Claude, Codex, and Google Antigravity.
API is the default and uses the group's existing AI provider configuration.

In **Site Settings → MCP**, choose an ACP agent for **Ask AI Provider**.
The administrator who first enables ACP becomes its Mealie account owner. Mealie records that administrator's household.
Select **Limit ACP to the Account Owner** to give ACP access to the owner alone.
Clear the checkbox to give ACP access to the owner's household. Other users use API mode.
If you enabled ACP before this setting was available, select **Save ACP Access** as the Mealie account owner.
Choose the access setting that fits your provider account's terms.

The owner signs in from the container terminal with the provider's native sign-in.
Use `codex` for Codex device sign-in or `agy` for Antigravity sign-in.
Use `claude` for Claude Console sign-in and API billing. See [Anthropic's commercial terms and authentication requirements](https://code.claude.com/docs/en/legal-and-compliance).

```bash
docker compose exec --user root mealie mealie-acp-login codex
```

The login command hands control of the terminal to the provider process.
The provider manages its credentials in a private directory.
Mealie's web application has no access to that directory.
Choose **Restart Agent** after sign-in so the agent can load the new credentials.

Ask AI connects to Mealie's private MCP listener when it creates or resumes a conversation.
The connection uses the signed-in user's Mealie permissions and does not prompt for OAuth.
The public MCP switch can remain off.
Ask AI shows the status of each tool call and displays Markdown in its replies.
When the agent supports images, attach or paste up to three photos per message.
Ask AI presents permission requests for Mealie tools and web search.
It rejects other ACP permission requests automatically.

Mealie monitors the selected agent and restarts it if it exits.
Ask AI resumes the user's ACP session after a restart.
Select **New Chat** in Ask AI to clear the conversation and start a fresh session.
The provider's retention settings govern its own conversation records.

ACP requires one Mealie worker and the image's default Docker entrypoint.
Mount a persistent volume at `/var/lib/mealie-acp` for provider credentials and history.
Keep the ACP volume outside `/app` and separate from Mealie's application data.
The entrypoint restricts both data directories to their respective container users.
Set `ACP_HOME` to use a different directory for the agent volume.

## Use Open Food Facts

1. Set `OPENFOODFACTS_URL` on the Mealie server to your Open Food Facts server, for example `https://off.example.com`, and restart Mealie.
2. Open **Site Settings → Open Food Facts** as an administrator and enter the sign-in password for that server's `/mcp` endpoint.
   To use an existing `food:read` OAuth token, select **Use an OAuth Access Token** and enter the token.
3. Select **Connect**.

In the Android app, open **More → Pantry → Scan Barcode**. Scan the package or enter its barcode. Review the product and select **Add to Pantry**.
Mealie adds the food to your household's stock. To create a food in the group, you need permission to organize the group.

In Ask AI, use an ACP provider to look up packaged foods, nutrition labels, and US price observations. The public Mealie MCP switch can remain off.

API clients with a Mealie access token can call `GET /api/households/pantry/barcodes/{barcode}` for the product label and source data. Keep leading zeros in the barcode.
To mark the product in stock, send its name in a JSON body to `POST /api/households/pantry/foods`.

## Connect a client

1. Add a remote MCP connection in your client's connector settings.
2. Enter the MCP URL from Mealie.
3. Select OAuth if the client asks for an authentication method.
4. Sign in to Mealie in the browser.
5. Check the client name and requested permissions.
6. Approve the connection.

Mealie supports dynamic client registration and HTTPS Client ID Metadata Documents.
Public clients use authorization codes with PKCE S256.
Native clients can use loopback callbacks with different local ports.
See the [ChatGPT authentication documentation](https://developers.openai.com/plugins/build/auth) for that client's OAuth requirements.

## Permissions and account controls

Read permissions start selected. Write permissions require explicit consent.
The profile permission identifies the account and remains required.
Separate scopes control read and write access for recipes, meal plans, shopping lists, pantry, and freezer.

Open **User Profile → Connected Apps** to remove permissions or revoke a connection.
Removing permissions takes effect immediately, including for existing tokens.
To add or restore permissions, connect the app again and select those permissions.
Account removal, credential resets, and household changes also invalidate affected access.
The administrator can disable MCP for the whole instance without disabling the normal Mealie API.

## Available tools

- Account profile identification.
- Recipe search, retrieval, creation, and name or description changes.
- Recipe images from a public image URL or from a one-time upload URL.

To set a recipe image from a local file, the client asks for an upload URL.
The client then sends the file with an HTTP `PUT` request, for example `curl --fail -T photo.jpg '<upload_url>'`.
The image data does not go through the MCP conversation.
Each upload URL is valid for one image, for one recipe, for 10 minutes.
An upload URL stops working when you remove the recipe write permission or disconnect the app.
- Meal plan retrieval, new entries, and entry changes.
- Shopping list retrieval, creation, and name changes.
- Shopping item addition, changes, deletion, and checked-state controls.
- Pantry stock lookup and updates to In Stock, Low, or Out.
- Freezer inventory, named locations, matched meal ingredients, and scheduled pulls.

The server checks OAuth scopes and Mealie permissions before each operation.
It does not expose every REST endpoint as an MCP tool.
Access tokens expire after 15 minutes. Refresh tokens expire after 30 days and rotate on use.
Mealie stores token hashes and encrypts registered client secrets with a key derived from its application secret.
Keep that secret stable across restarts so existing client credentials remain usable.
