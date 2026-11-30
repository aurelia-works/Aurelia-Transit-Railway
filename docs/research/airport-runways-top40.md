# Runways and lighting at the 40 busiest airports (2024 passengers)

For the airport planner redo (Aurelia Transit Railway, brief 5). Compiled 2026-11-30.

## How this was made
- **Ranking:** ACI World's final 2024 ranking (July 2025), as tabulated on Wikipedia's "List of busiest airports by passenger traffic".
- **Runways:** lengths and widths from the OurAirports runways.csv (ft converted to m).
- **Parallel spacing:** worked out from published threshold coordinates (OurAirports, and AirNav for US airports). Every spacing is approximate ("~").
  - C = close (under 760 m / 2,500 ft); W = wide.
  - Cross = the runway centrelines intersect.
- **Lighting:**
  - US airports: AirNav (FAA data). AirNav often gives one approach-light entry per runway, so which end has which system is sometimes unclear.
  - Other airports: only from AIPs actually read (AMS, DXB, HKG, ICN, IST, SIN). "?" means not found.
- **Abbreviations:**
  - A2 = ALSF-2 (730 m, CAT II/III). MR = MALSR, MF = MALSF, M = MALS (430 m, medium intensity).
  - RCL = in-pavement runway centreline lights. TDZ = touchdown zone lights.
  - EAT = end-around taxiway. RET = rapid exit taxiway.

## Table

| # | Code | City | Mpax | Runways (L×W m) | Parallel spacing (~m) | Cross | EAT | RETs | Runway lighting | Taxiway lighting |
|---|---|---|---|---|---|---|---|---|---|---|
|1|ATL/KATL|Atlanta|108.1|8L/26R 2743×46; 8R/26L 3048×46; 9L/27R 3776×46; 9R/27L 2743×46; 10/28 2743×46|8L–8R 306 C; 9L–9R 321 C; 8R–9L 1345 W; 9R–10 1283 W|no|Yes: Twy Victor, 1,280 m long, 9 m below Rwy 8R's extended centreline|not documented|A2 on 8L/26R, 9R/27L, 10/28; MR on 8R/26L; M on 9L/27R; RCL all; TDZ on the A2 runways|?|
|2|DXB/OMDB|Dubai|92.3|12L/30R 4351×60; 12R/30L 4447×60|384 C|no|?|Paired L/R exits, 3 per side per direction, at 1,775–2,881 m from the displaced threshold, steps about 350–600 m (AIP AD 2.20)|ICAO CAT III approach lights 900 m with sequenced flashers and red side barrettes for 270 m, all ends; TDZ 900 m; RCL 15 m; edge 60 m|Green CL 15 m (7.5 m on curves); blue inset edge lights at turns only|
|3|DFW/KDFW|Dallas–Fort Worth|87.8|18L/36R 4085×46; 18R/36L 4084×46; 17C/35C 4084×46; 17R/35L 4084×61; 17L/35R 2591×46; 13L/31R 2743×61; 13R/31L 2835×46|18R–18L 364 C; 17R–17C 364 C; 18L–17R 1942 W; 17C–17L 1520 W; 13L–13R 4420 W|no|Yes: SE (early 2000s) and NE (2022)|not documented|A2 on 18R/36L, 17C/35C, 17L/35R; MR on the rest; RCL all; TDZ on most ends|?|
|4|HND/RJTT|Tokyo Haneda|85.9|16L/34R 3360×61; 16R/34L 3000×61; 04/22 2500×61; 05/23 2500×61|16L–16R 1698 W|04/22 × 16R/34L|?|?|?|?|
|5|LHR/EGLL|London Heathrow|83.9|09L/27R 3901×50; 09R/27L 3658×50|1414 W|no|?|RET N6 on 27L; distances not documented|CAT IIIB on all runways (non-official briefing), so precision approach lights, RCL and TDZ|Green CL; red stop bars|
|6|DEN/KDEN|Denver|82.4|16R/34L 4877×61; 16L/34R, 17L/35R, 17R/35L, 7/25, 8/26 all 3658×46|16R–16L 794; 17R–17L 1599 W; 16L–17R 2281 W; 7–8 4109 W|no (pinwheel)|no|not documented|A2 and MR on all four N–S runways; MR on 7/25 and 8/26; RCL all; TDZ on most ends|?|
|7|IST/LTFM|Istanbul|80.1|16L/34R 3750×45; 16R/34L 3750×60; 17L/35R 4100×60; 17R/35L 4100×45; 18/36 3060×45; 09/27 2820×45|16L–16R 206 C; 17L–17R 209 C; 16L–17R 1281 W; 17L–18 2421 W|no|Yes, two|?|60 m runways: CAT III 900 m with barrettes, TDZ 900 m, RCL 15 m. 45 m runways: CAT I 900 m, no RCL or TDZ. 18/36: CAT III. Edge 60 m|CL on all taxiways; edge lights on curves|
|8|ORD/KORD|Chicago O'Hare|80.0|9L/27R 2286×46; 9C/27C 3427×61; 9R/27L 3432×46; 10L/28R 3962×46; 10C/28C 3292×61; 10R/28L 2286×46; 4L/22R 2286×46; 4R/22L 2461×46|9C–9R 492 C; 10L–10C 373 C; 10C–10R 943 W; 9L–9C 1614 W; 9R–10L 1651 W|4L/22R × 9C and 9R|?|not documented|A2 on all six E–W runways; MR on 4L/4R; RCL all; TDZ on nearly all ends|?|
|9|DEL/VIDP|Delhi|77.8|09/27 2816×45; 10/28 3813×45; 11R/29L 4430×60; 11L/29R 4170×45|11L–11R 381 C; 10–11L 2211 W|no|?|?|Rwy 11: CAT III approach lights; Rwy 10: CAT I (non-official briefing)|?|
|10|PVG/ZSPD|Shanghai Pudong|76.8|16L/34R 3800×60; 16R/34L 3800×60; 17L/35R 4000×60; 17R/35L 3400×60; 15/33 3400 (test flights)|16L–16R 431 C; 17L–17R 481 C; 16R–17L 2265 W|no|Studied only|?|?|?|
|11|LAX/KLAX|Los Angeles|76.6|6L/24R 2721×46; 6R/24L 3310×46; 7L/25R 3930×46; 7R/25L 3382×61|6L–6R 214 C; 7L–7R 244 C; 6R–7L 1386 W|no|?|not documented|MR on 6R/24L and 7L/25R; A2 and MR on 6L/24R and 7R/25L; RCL all; TDZ on 6R, 7L, 24R, 25L|?|
|12|CAN/ZGGG|Guangzhou|76.4|01L/19R 3400×45; 01R/19L 3600×45; 02L/20R 3800×60; 02R/20L 3800×60; 03/21 3600×45|02L–02R 462 C; 01L–01R 938 W; 01R–02L 2148 W; 02R–03 1498 W|no|Planned|?|?|?|
|13|ICN/RKSI|Seoul Incheon|71.2|15L/33R 3750×60; 15R/33L 3750×60; 16L/34R 4000×60; 16R/34L 3750×60|15L–15R 426 C; 16L–16R 414 C; 15R–16L 2064 W|no|?|From threshold: 15L 1600, 1950, 2050, 2250, 2566 m; 16R 1600, 1900, 2200, 2500 m; 16L 2050, 2550 m (AIP)|ALSF-II 900 m all ends; TDZ 900 m; RCL 15 m; edge 60 m|CL 15 m straight, 3.75–7.5 m on curves; edge 60 m straight, 15 m on curves|
|14|CDG/LFPG|Paris CDG|70.3|08L/26R 4215×45; 08R/26L 2700×60; 09L/27R 2700×60; 09R/27L 4200×45|08L–08R 387 C; 09L–09R 384 C; north pair to south pair ~3000 W|no|?|?|?|?|
|15|SIN/WSSS|Singapore|67.7|02L/20R, 02C/20C, 02R/20L all 4000×60|02L–02C 1589 W; 02C–02R 1814 W|no|Yes, noted|Yellow RETILs at 100 m intervals on 02C/20C|?|Green CL with route switching; blue edge lights on curves, blue markers on straights|
|16|PEK/ZBAA|Beijing Capital|67.4|18R/36L 3200×50; 18L/36R 3800×60; 01/19 3800×60|18R–18L 1956 W; 18L–01 1520 W|no|Sunken EAT in use|?|?|?|
|17|AMS/EHAM|Amsterdam|66.8|18R/36L 3800×60; 18C/36C 3300×45; 18L/36R 3400×45; 06/24 3439×45; 09/27 3453×45; 04/22 2020×45|18R–18C 2096 W; 18C–18L 2770 W|09/27 × 18L/36R|Yes, location unclear|All 30°, turn-off radius 300–550 m; 06 ×3, 27 ×3, 18C ×3, 18R ×2, 36C ×2, 36R ×2, 09 ×1|CAT III 900 m on 06, 18C, 36C, 36R, 18R; 750 m on 27; SALS 450 m on 04/22; TDZ 900 m; RCL 15 m (none on 04/22); edge 60 m on 06/24 and 18R/36L, 30 m elsewhere|Green CL; blue edge only on curves, reflective markers on straights|
|18|MAD/LEMD|Madrid|66.1|14L/32R 3500×60; 14R/32L 3988×60; 18L/36R 3500×60; 18R/36L 4350×60|18L–18R 1308 W; 14L–14R 1895 W|no (two pairs in a V)|?|?|?|?|
|19|JFK/KJFK|New York JFK|63.3|4L/22R 3682×61; 4R/22L 2560×61; 13L/31R 3048×61; 13R/31L 4423×61|4L–4R 915 W; 13L–13R 2045 W|4L/22R × 13L and 13R|?|not documented|A2 on 4R and 22L; 13L A2 and lead-in lights; MR on 31R; RCL all; TDZ on 4L, 4R, 22L, 13L, 31R|?|
|20|BKK/VTBS|Bangkok|62.2|01/19 4000×60; 02L/20R 4000×60; 02R/20L 3700×60|02L–02R 400 C; 02R–01 2198 W|no|?|?|?|?|
|21|FRA/EDDF|Frankfurt|61.6|07L/25R 2800×45; 07C/25C 4000×60; 07R/25L 4000×45; 18/36 4000×45 (take-off only)|07C–07R 515 C; 07L–07C 1401 W|no|Yes, round the 25 thresholds|?|?|?|
|22|SZX/ZGSZ|Shenzhen|61.5|15/33 3400×45; 16L/34R 3800×60; 16R/34L 3600×45|16L–16R 549 C; 15–16L ~1588|no|?|?|?|?|
|23|CLT/KCLT|Charlotte|58.8|1L/19R 2743×46; 1R/19L 3048×46; 18/36 2644×46|1L–1R 1308 W; 1R–18 1521 W|no|?|not documented|A2 on 1L/19R and 18/36; A2 and MR on 1R/19L; RCL all; TDZ on 1R, 1L, 19R, 36|?|
|24|LAS/KLAS|Las Vegas|58.4|8L/26R 4522×46; 8R/26L 3208×46; 1L/19R 2978×46; 1R/19L 2978×46|8L–8R 297 C; 1L–1R 291 C|1L and 1R × 8L/26R|?|not documented|M on 8L/26R; MF on 8R/26L and 1L/19R; none on 1R/19L; RCL not listed; no TDZ|?|
|25|MCO/KMCO|Orlando|57.2|18L/36R 3659×61; 18R/36L 3659×61; 17R/35L 3048×46; 17L/35R 2744×46|18R–18L 455 C; 17R–17L 1311 W; 18L–17R 2571 W|no|?|not documented|A2 on all four; RCL all; TDZ on 36R, 36L, 17R/35L, 17L/35R|?|
|26|KUL/WMKK|Kuala Lumpur|57.0|14L/32R 4124×60; 14R/32L 4050×60; 15/33 3960×60|14L–14R 2457 W; 14R–15 2215 W|no|?|?|?|?|
|27|MIA/KMIA|Miami|55.9|9/27 3967×46; 8R/26L 3202×61; 8L/26R 2621×46; 12/30 2853×46|8L–8R 247 C; 8R–9 1561 W|9/27 × 12/30|Yes, ~350 m past the end of 9/27|not documented|MR on 9/27, 8R and 12; MF on 26L; M on 30; none on 8L/26R; RCL all; TDZ only on 8R|?|
|28|BCN/LEBL|Barcelona|55.0|06L/24R 3353×60; 06R/24L 2660×60; 02/20 2530×45|06L–06R 1352 W|02/20 × 06L/24R|Yes, at the 24R end|?|?|?|
|29|TFU/ZUTF|Chengdu Tianfu|54.9|01/19 4000×60; 02/20 3200×45; 11/29 3800×45|01–02 ~2397 W|no|?|?|?|?|
|30|BOM/VABB|Mumbai|54.8|09/27 3509×60; 14/32 2871×45|none|09/27 × 14/32|?|?|?|?|
|31|CGK/WIII|Jakarta|54.8|07R/25L 3660×60; 07L/25R 3600×60; 06/24 3000×60|07L–07R 2417 W; 06–07L ~505 C|no|?|?|?|?|
|32|HKG/VHHH|Hong Kong|53.1|07L/25R, 07C/25C, 07R/25L all 3800×60|07L–07C 1640 W; 07C–07R 1555 W|no|?|RETILs: 07L ×3, 25R ×3, 07C ×5, 25C ×5, 07R ×1, 25L ×1|900 m precision approach lights all ends (CAT III 07L/25C, CAT II 07C/07R/25L, CAT I 25R); TDZ 900 m all ends; RCL 15 m (30 m on 07R/25L); edge 58–60 m|CL on all taxiways; edge lights on some sections|
|33|DOH/OTHH|Doha|52.7|16L/34R 4850×60; 16R/34L 4250×60|1998 W|no|?|?|?|?|
|34|SEA/KSEA|Seattle|52.6|16L/34R 3627×46; 16C/34C 2873×46; 16R/34L 2591×46|16L–16C 225 C; 16C–16R 527 C|no|?|not documented|A2 and MR; RCL all; TDZ on 16L, 34R, 16C, 16R|?|
|35|PHX/KPHX|Phoenix|52.3|8/26 3502×46; 7L/25R 3139×46; 7R/25L 2377×46|7L–7R 245 C; 8–7L 1088 W|no|?|not documented|MF on 8; MR on 7L, 7R, 25L; RCL not listed; no TDZ|?|
|36|SFO/KSFO|San Francisco|52.3|10L/28R 3618×61; 10R/28L 3469×61; 1L/19R 2332×61; 1R/19L 2640×61|10L–10R 228 C; 1L–1R 228 C|All four (two crossed close pairs)|One near 28R|not documented|A2 on 10L/28R; MR on 10R/28L; MF on 1R/19L; none on 1L/19R; RCL all; TDZ on 28R and 19L|?|
|37|MNL/RPLL|Manila|50.1|06/24 3737×60; 13/31 2258×45|none|probably|?|?|?|?|
|38|PKX/ZBAD|Beijing Daxing|49.4|17L/35R 3800×60; 17R/35L 3800×45; 01L/19R 3400×60; 11L/29R 3800×60|17L–17R 759; 01L–17L 2418 W|no|Yes, ~375 m from the threshold|?|?|?|
|39|JED/OEJN|Jeddah|49.1|16L/34R 4000×60; 16C/34C 4000×60; 16R/34L 3800×60|16R–16C 2099 W; 16C–16L 1716 W|no|?|?|?|?|
|40|FCO/LIRF|Rome|48.9|16L/34R 3902×60; 16R/34L 3902×60; 07/25 3300×45 (16C/34C not in the dataset)|16L–16R 3783 W (staggered)|07/25 × 16R/34L|?|?|?|?|

## General rules (values found in a named source)

**Runway edge lights**
- FAA AC 150/5340-30J draft, 2.3.1.2.1: at most 200 ft (61 m) apart, 2–10 ft (0.6–3 m) outside the pavement edge (10 ft on jet runways). In-pavement edge lights only where aircraft may roll over them.
- ICAO Annex 14 (as quoted): at most 60 m apart on instrument runways. The AIPs read use 60 m; AMS uses 30 m on some runways.
- Fixture height: Flight Light's FAA L-861 spec sheet gives 14 in (0.36 m) as standard, with 20, 24 and 30 in for snow areas, on a 1.5 in or 2 in frangible coupling to an L-867 base or a stake.

**Runway centreline lights (RCL)**
- FAA: every 50 ft (15 m).
- Colours (AC 150/5340-4C): white, then alternating red/white from 900 m to 300 m before the end, then red for the last 300 m. DXB's AIP adds yellow edge lights for the last 600 m.
- ICAO as quoted: 7.5 or 15 m for CAT III, up to 30 m otherwise.

**Touchdown zone lights (TDZ)**
- Two rows of 3-light bars either side of the centreline, first bar 100 ft from the threshold (AC 150/5340-4C).
- 900 m long in every AIP read (DXB, AMS, ICN, HKG, IST).

**Approach lights**
- ALSF-2 2,400 ft (~730 m); MALSR/MALSF/MALS 1,400 ft (~430 m) (AirNav).
- ICAO CAT I/II/III systems 900 m (AIPs). AMS 27: 750 m. SALS: 450 m.
- CAT III red side barrettes for the inner 270 m (DXB). Sequenced flashers on the outer 600 m (DXB, IST).

**Taxiway lights**
- Centreline (ICAO, via ADB Safegate's matrix): at most 30 m on straights (CAT I), 15 m (CAT II/III); 7.5–15 m on curves; 15 m on rapid exits. DXB 15/7.5 m; ICN 15 m and 3.75–7.5 m.
- Edge (FAA): at most 200 ft (61 m) on straights, at least 3 lights on curves over 30°. ICN 60 m straight, 15 m on curves.
- Every non-US airport checked guides with green in-pavement centreline lights; blue edge lights mainly on curves.

**Rapid exit taxiways**
- 30° to the runway centreline (FAA AC 150/5300-13B; AMS AIP, turn-off radius 300–550 m).
- First at 1,600–1,800 m from the threshold, then every 300–600 m to about 2,600–2,900 m (DXB, ICN).

**End-around taxiways**
- Centreline at least 1,500 ft (457 m) beyond the departure end (MDPI paper citing FAA). Sometimes sunken (ATL, 9 m).

**Widths and separations**
- Runways: 45–46 m standard, 60–61 m on main and A380 runways.
- ICAO 2017 Annex 14 amendment material: taxiway-to-taxiway 76 m (code E), 91 m (code F); code F runway-to-taxiway proposed 180 m.

## Patterns for the planner
- **Close pairs are the norm:** 21 of 40 have at least one close parallel pair; PKX (759 m) and DEN (794 m) sit at the line.
- **Close spacings cluster:** ~205–250 m (US 700–800 ft pairs, IST), ~290–390 m (ATL, LAS, DXB, CDG, DEL, DFW, ORD), ~400–550 m (ICN, PVG, CAN, MCO, BKK, FRA, ORD, SZX, SEA).
- **The big-hub template is close pairs set wide apart:** two or three close pairs 1.3–2.6 km apart (ATL, DFW, CDG, PVG, ICN, LAX, MCO, ORD). Airports with only wide parallels (LHR, SIN, HKG, DOH, JED, KUL, MAD, PEK) use ~1.3–2.1 km.
- **Crossing runways are an older-airport feature:** 10 of 40 (HND, ORD, AMS, JFK, LAS, MIA, BCN, BOM, SFO, FCO), MNL probably. No post-1990 greenfield airport crosses (DEN, IST, PKX, TFU, HKG, SIN, DOH).
- **End-around taxiways are rare but growing:** ATL, DFW (two), IST (two), MIA, FRA, BCN, SFO, AMS, PEK, PKX, SIN; ~350–450 m or more past the runway end.
- **Lighting:** a main runway has a 900 m (ICAO) or 730 m (ALSF-2) approach system, 15 m RCL, 900 m TDZ and edge lights about every 60 m. Most US runways have RCL; LAS and PHX list none.
- **Taxiways:** green centreline is the main guidance outside the US; blue edge lights mainly on curves.

## Gaps
- Runway lighting is "?" for about 20 airports (the Japanese and Chinese AIPs aren't openly fetchable; others weren't read).
- US taxiway lighting wasn't checked per airport.
- Elevated vs inset edge lights is rarely stated; DXB's inset taxiway edge lights are the only explicit case.
- Two OurAirports entries look stale (SZX 16R, DEL 11L flagged unlit). BKK's renumbered runways need a spot check.

## Sources
- ACI final 2024 ranking: https://aci.aero/2025/07/08/worlds-busiest-airports-revealed-in-final-global-rankings/
- Wikipedia, busiest airports: https://en.wikipedia.org/wiki/List_of_busiest_airports_by_passenger_traffic
- OurAirports runways.csv: https://raw.githubusercontent.com/davidmegginson/ourairports-data/main/runways.csv
- AirNav (FAA data): https://www.airnav.com/airport/KATL, and the same page for KDFW, KDEN, KORD, KLAX, KJFK, KCLT, KLAS, KMCO, KMIA, KSEA, KPHX, KSFO
- AIPs: AMS https://eaip.lvnl.nl/web/2025-04-03-AIRAC/html/eAIP/EH-AD-2.EHAM-en-GB.html · DXB https://www.gcaa.gov.ae/en/ais/AIPHtmlFiles/AIP/Current/AIRACs/2026-P06/pdf/AD-2.OMDB.pdf · HKG https://www.ais.gov.hk/eaip_20250710/2025-09-04-000000/html/eAIP/VH-AD-2-VHHH-en-US.html · SIN https://aim-sg.caas.gov.sg/aim-content/uploads/aip/15-JUL-2026/AIP/2026-07-09-000000/html/eAIP/SG-AD-2-WSSS-en-GB.html · ICN https://aim.koca.go.kr/eaipPub/Package/2026-01-08/html/eAIP/KR-AD-2.RKSI-en-GB.html · IST https://www.dhmi.gov.tr/AIPDocuments/LT_AD_2_LTFM_en.pdf
- BA Virtual aerodrome briefings (non-official): EGLL, EDDF, VIDP
- ATL Taxiway Victor: https://aviationweek.com/atlanta-completes-its-end-around-taxiway
- DFW EATs: https://airportimprovement.com/article/another-end-around-taxiway-yields-many-benefits-dallas-fort-worth-int-l/
- End-around taxiway study (MDPI): https://mdpi.com/2076-3417/14/8/3500
- FAA AC 150/5340-30J draft: https://www.faa.gov/documentLibrary/media/Advisory_Circular/draft-150-5340-30J.pdf
- FAA AC 150/5340-4C: https://www.faa.gov/documentLibrary/media/Advisory_Circular/AC_150_5340-4C.pdf
- FAA AC 150/5300-13B: https://www.faa.gov/documentLibrary/media/Advisory_Circular/AC-150-5300-13B-Airport-Design-Chg1-w-errata.pdf
- ADB Safegate ICAO visual aids matrix: https://adbsafegate.com/media/3tkmclpc/visual-aids-per-opearational-category-icao-9th-ed.pdf
- ICAO Annex 14 amendment slides (2017): https://www.icao.int/MID/Documents/2017/NCLB-Aerodrome%20Certification%20Wksp-Trg/Day%205-PPT18-AttA-SL17-044e-Proposed%20Amento%20An14%20Vol%20I.pdf
- Flight Light L-861 spec sheet: https://flightlight.com/app/uploads/2019/03/LED-Runway-Edge-Light-FAA-L-861-L-861E.pdf
- PPRuNe threads (forum, non-official): wrap-around taxiways, light spacings
