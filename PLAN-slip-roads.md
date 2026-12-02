# Plan: slip roads that join a city road (Stratos)

Idea 1 of the US highway study (`docs/research/stratos-highway-study.md`), picked by Jah on the check-in page, 2026-12-01.

Why it takes several phases: junction arms are two-way with one lane each way (`JunctionTemplates.twoWay`), roads join
only end to end, and there was no one-way layout. Each phase is one branch and one PR.

| Phase | What works after it | Agent time | State |
|---|---|---|---|
| 1 | A "Slip road" layout: 13 wide, one lane, one way the way it is drawn, its hidden MTR track one way on both driving sides. Slip roads join each other end to start only. | 1 h | Done (a9008dd5e) |
| 2 | A junction arm can be one way (arm model change, no visible change; existing junction tests untouched). | 2-3 h | Done: arms carry a flow (both, in, out), saved under the new `armFlows` key; wrong-way joins refused (`ONE_WAY_ARM_AGAINST`) |
| 3 | A slip road meets a city road at a T-junction: it turns in or out, one way. | 2 h | Done: the junction tool puts a slip road's free end on a T's stem (traffic in at its end, out at its start); give-way line across the whole lane on an in-arm, none on an out-arm. City-17 only: city-29 has two lanes each way and no junction takes it yet (open, needs multi-lane arms) |
| 4 | A slip road leaves and joins the side of a highway with a taper (diverge and merge lane). | 3-4 h | Done (Jah said go past the tripwire): ramps saved on the highway (`ramps` key), ports 2+, one-way rail off the outside lane over a 183-block taper, paved wedge to the gore; Roads setting "Slip road ramps" puts an exit and entry on each carriageway around the middle |
| 5 | A diamond interchange template: four slip roads, the highway and a crossing road placed in one go. | 2-3 h | Waits on 4. No road bridge or highway crossroads exists today, so the crossing road needs one of them first |

Real numbers used (FDOT Design Manual 2021, chapter 211): one-lane ramp 15 ft travelled way, ramp grade up to 7 % at
25-30 mph; TxDOT minimum radius 231 ft (70 m) at 30 mph.

## Step 4 design (from probes, 2026-12-01)

- Probes passed: MTR lays one rail between parallel headings 5-16 blocks apart over 30-183 blocks; a 400-block dual-33 plans; a slip-13 drawn touching a dual-33 plans.
- Length: FDM 211.2.4 merging taper L = W x S (W 12 ft, S 50 mph for the dual group's 80 km/h) = 600 ft = 183 blocks at 1 block = 1 m. FDM 211.13 sends acceleration and deceleration lane lengths to AASHTO Green Book 2011 Tables 10-3 and 10-5 (not read), so use the taper-type terminal (allowed at 50 mph and up).
- Shape: ramps saved on the highway (`ramps` key: along, exit or entry, which carriageway), like `stop` splits the median track: the outside lane rail split at a new node, a one-way rail to a ramp port beside the hard shoulder; paving and gore from `Rasteriser.junction` columns.
- Why it is big: road ports are only ends 0/1 and 2+ means a junction arm, so ramp ports need their own numbering through `RoadJoins`, `RoadGraph` (taken, joins, followers, stillJoins), rebuilds and the side switch.
