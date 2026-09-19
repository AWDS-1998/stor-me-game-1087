# sky_dash_bid_next_fly — art spec

0. Modifier obligations (wide-hud):
   - HUD is a full-width top banner (y: 0 to 18u) across screen width w.
   - Score centered with vertical divider ticks flanking it; pause button integrated into the right banner slot.

1. Background motif (sticker-pop):
   - 18 drifting confetti shapes: 4-point stars (size 2.5u) and diamonds (size 3u) scattered across sky.
   - Confetti drifts horizontally at groundScroll * 0.4f with gentle sinusoidal flutter.
   - Ground strip carries white die-cut serrated sticker border along horizon.

2. Silhouette family:
   - Gate pillars and caps styled as die-cut stickers: chamfered 3.5u corners with 1.4u white backing border.
   - Coins become faceted hexagonal sticker tokens with inner star stamp.

3. Face system:
   - Bird hero styled as a die-cut vinyl sticker: double-outline (outer white halo 2.2u, inner dark ink).
   - Large sticker eye with star-shaped white glint pupil and sweet rosy blush sticker cheek.

4. Outline signature:
   - Sticker pop signature: thick outer white rim (TEXT_LIGHT, width inkFor * 1.8f) followed by dark inner ink.
   - inkFor ratio set to 0.11f (clamped 0.8u to 2.2u).

5. HUD identity:
   - Full-width top banner bar in withAlpha(PANEL_BG, 230) with lower white border rim (1.5u).
   - Centered score flanked by subtle vertical divider tick lines; best score chip docked left.

6. Panel & button system:
   - Die-cut sticker edge cards: white border flange (1.8u outer stroke in TEXT_LIGHT) with 10u rounded corners.
   - Buttons: white sticker rim border, 0.5f height pill radius, crisp 2.5u drop shadow.
   - Difficulty chips: die-cut sticker badges with white perimeter stroke.

7. Particle language:
   - burst emits 16 spinning confetti diamonds and star shards fluttering down with air resistance.

8. Motion signature:
   - Poppy scale overshoot on flap (scale 1.25x decaying with elastic bounce).

pair: sticker-pop/wide-hud   batch: 1087
commit: 1, 2, 4, 5, 6, 7
three non-colour differences a reviewer will name (vs the SAME game in the previous batch):
  1. Scattered floating confetti diamonds & stars replacing 1086's horizontal sunset vapor scanlines & sun disc
  2. Die-cut sticker props with dual white outer / dark inner border replacing 1086's smooth 0px ink capsules
  3. Full-width top banner wide-HUD with vertical divider ticks replacing 1086's wide-radius floating pill HUD
forbidden: sections 5 and 6, constant names, helper signatures, Sfx
