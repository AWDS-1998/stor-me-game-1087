# Art Direction Spec: meteor_dodge_urial_umbra_jade
**artKey/modifier**: `comic-halftone/ink-none`

### 1. Background Motif
- Pop-art comic halftone dot matrix: 30 staggered raster halftone dots flowing vertically with `starScroll`.
- Large pop-art comic planetary disc (radius 18u) with internal halftone raster spots.

### 2. Silhouette Family & Props (ink-none)
- Zero dark outlines anywhere: ink stroke removed completely.
- Depth carried by 0.8u drop shadows, layered silhouettes, and 10% darken rims.
- Player spaceship (`drawShip`): Sleek pop-art rocket silhouette with layered swept delta wings, comic teardrop canopy dome, and stylized comic exhaust jet.
- Meteors (`drawMeteor`): Layered cratered asteroid orbs with offset crescent shadow rim, crater insets, zero ink.

### 3. Face System
- Cockpit dome with interior comic reflection highlight and pilot silhouette.

### 4. Outline Signature (ink-none)
- `inkFor` = 0f. Zero strokes drawn; edges defined purely by solid tone contrasts, 0.8u offset drop shadows, and subtle rim darkening.

### 5. HUD Geometry
- Comic speech-bubble score pill with subtle speech tail pointing upward, soft 0.8u drop shadow, zero ink contour.
- Lives displayed as layered pop-art comic hearts with 10% darker shadow rim.

### 6. Panel & Button Shapes (ink-none)
- Panels (`drawPanel`): Comic burst thought-box with chamfered corner cuts, 0.8u offset shadow, warm paper rim, zero black stroke.
- Buttons (`drawButton`, `drawChip`): Layered pop-art rounded slabs with 0.8u bottom press bevel, zero ink stroke.

### 7. Particle Language
- Comic halftone "bang" flecks: 4-pointed micro-stars and diamond pop dots.

### 8. Motion Signature
- Exaggerated comic spring and snappy dodges.
