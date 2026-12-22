Backend account reset
=====================

Install this small plugin alongside LimboAuth on Velocity, and the matching
LuckyWars Fabric JAR on the main backend registered as `server`.

`/unreg <name>` is an unprefixed backend command. It requires operator level4
and a genuine player or server-console source. Nicknames are restricted to
1-16 ASCII letters, digits and underscore. Console requests need at least one
connected player to carry the proxy message; an empty network can still use
LimboAuth's own `forceunregister <name>` directly in the Velocity console.

The proxy invokes LimboAuth's native `forceunregister` as its real console.
LimboAuth owns account deletion, its unregister event, cache eviction and the
online player's disconnect. The bridge never reads passwords or password hashes
and does not edit the database or LuckyWars player statistics itself.

Both message channels are consumed before origin checks. Client-origin messages
are dropped, only the configured main backend is admitted, and player requests
must match the carrier's UUID. Requests are deduplicated and bounded. Replies
must match a pending request, its carrier and a15-second real-time deadline.
The command is not exposed to item/command-block impersonation or normal players.
No client mod, new network port, credential file or open HTTP reset endpoint.

Build with Java25 using the exact installed Velocity JAR:
`gradlew -p velocity-bridge -PvelocityJar=/absolute/path/velocity.jar build`
The protocol source is shared with the Fabric project in `proxy-protocol/`.
