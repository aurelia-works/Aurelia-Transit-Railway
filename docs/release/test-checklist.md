# 1.2.1: in-game test checklist

About 45 minutes, most important first. Stop and file a bug at the first crash. Use a new superflat world where nothing else is said, and a copy of an old world, never the only one.

Set up first (5 min): the release jar `ATR-fabric-4.0.5+atr.1.2.1-mc1.20.1.jar`, Fabric Loader, Fabric API for 1.20.1, and no other `mtr` jar. Keep `logs/latest.log` from every run. The game tests cover the blocks, the track and the trains of test 1 and the packets of test 2. What only a person can judge is how it looks and whether it is clear.

| # | Test | What to do | Pass |
|---|---|---|---|
| 1 | First railway (8 min) | New superflat world, creative. Panel, Home, "Get Line Builder". Right-click three places 100 to 250 blocks apart, doing only what the screen says. Ride the train. Then sneak + right-click three times. | You never have to guess the next step. Each place becomes a station, a train comes and stops at all three. Afterwards the land is as it was. |
| 2 | The preview stays (6 min) | Plan a station with the wrench. Walk 200 blocks away and back, press F3+T, go to the Nether and back, hold the Line Builder and put it away. On a server or LAN world that stays open, leave and rejoin. | The preview is there each time. In the Nether after a rejoin, chat says where the plan is. |
| 3 | Shader pack (4 min) | Turn on a shader pack with Iris. Plan a station, then hold the Line Builder. | Both previews can be seen by day and by night. |
| 4 | Real land (6 min) | In a normal world, use the Line Builder across a river, up a hill, along a cliff and over a cave. | The game does not stop for a moment when you look or click. The stations stand on the land, and the track has no gaps. |
| 5 | Your own buildings (3 min) | Put a small house with a door where the next station would go, and click there. | It refuses and names a block that is in the way. The house is untouched. |
| 6 | Old world (5 min) | Open a copy of a world from 1.2.0 with lines and built stations. | Trains run, stations look the same, and nothing is missing. |
| 7 | Two players (8 min) | On a server, both ride one train. One plans and builds a station while the other builds a line. One leaves halfway and rejoins. | Both see the same train, doors and buildings. Nobody is kicked. Each undo takes back only that player's work. |
| 8 | Dashboard and map (4 min) | Open both. Search a station, click a line, rename a platform, restart the game. | Lines and trains show in the right place, and the new name is still there. |
| 9 | Station Studio (4 min) | Change tracks and city, press Build it, then undo. | The station matches the picture in the Studio, and undo puts the land back. |
| 10 | 1.20.4 (5 min) | Repeat test 1 with the 1.20.4 jar. | As in test 1. |
