# Plan: slip roads that join a city road (Stratos)

Idea 1 of the US highway study (`docs/research/stratos-highway-study.md`), picked by Jah on the check-in page, 2026-12-01.

Why it takes several phases: junction arms are two-way with one lane each way (`JunctionTemplates.twoWay`), roads join
only end to end, and there was no one-way layout. Each phase is one branch and one PR.

| Phase | What works after it | Agent time | State |
|---|---|---|---|
| 1 | A "Slip road" layout: 13 wide, one lane, one way the way it is drawn, its hidden MTR track one way on both driving sides. Slip roads join each other end to start only. | 1 h | Done (a9008dd5e) |
| 2 | A junction arm can be one way (arm model change, no visible change; existing junction tests untouched). | 2-3 h | Done: arms carry a flow (both, in, out), saved under the new `armFlows` key; wrong-way joins refused (`ONE_WAY_ARM_AGAINST`) |
| 3 | A slip road meets a city road at a T-junction: it turns in or out, one way. | 2 h | Done: the junction tool puts a slip road's free end on a T's stem (traffic in at its end, out at its start); give-way line across the whole lane on an in-arm, none on an out-arm. City-17 only: city-29 has two lanes each way and no junction takes it yet (open, needs multi-lane arms) |
| 4 | A slip road leaves and joins the side of a highway with a taper (diverge and merge lane). | 3-4 h | Not started |
| 5 | A diamond interchange template: four slip roads, the highway and a crossing road placed in one go. | 2-3 h | Not started |

Real numbers used (FDOT Design Manual 2021, chapter 211): one-lane ramp 15 ft travelled way, ramp grade up to 7 % at
25-30 mph; TxDOT minimum radius 231 ft (70 m) at 30 mph.
