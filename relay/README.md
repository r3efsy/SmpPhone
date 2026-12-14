# Mars Phone relay

Upload `index.js` and `package.json` to a Node.js server (e.g. Wispbyte), set the main file to `index.js`, start it.
It listens on the panel's port (SERVER_PORT) or 12361. No npm packages needed.
Console shows "Mars Phone relay listening on port ..." when it's running, and "joined <name>" when phones connect.
`queue.json` holds messages for players who are offline (kept 7 days).
