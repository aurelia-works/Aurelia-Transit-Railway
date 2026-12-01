# Rail drawing proof (#238)

`RailProof.java` places MTR's default 3D rail model (`assets/mtr/models/rail/rail.obj`, repeat interval 0.5) along real `RailMath` curves from the Transport Simulation Core jar, twice: with RenderRails' per-frame transform from before #238, and with `RailDrawCache.modelMatrix` (baked relative to the 16x16 cell, then moved by the draw-time translate). It writes `before.obj`, `after.obj` (grouped by cell) and `stats.txt` with the largest gap between the two.

    javac -cp joml-1.10.5.jar:<ATR>/libs/Transport-Simulation-Core-0.0.1.jar:<ATR>/libs/Shadow-Libraries-util-0.0.1.jar -d cls RailProof.java
    java -cp cls:<same jars> RailProof rail.obj out

`render.py` renders both OBJ files in Blender (the `bpy` 5.3 wheel, Cycles on the CPU): `python render.py -- out`. The model is untextured.
