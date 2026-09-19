# whack_mole_fly_xbox_seek — art spec
artKey: space-opera
modifier: pulse-idle
family: sweeping aerodynamic curves and celestial saucers
r3_deltas: [1, 2, 6, 7]

background:
  motif: ringed gas giant planet with glowing equatorial ring + constellation vector starfield
  scenery: large ringed planet (SCENE_FAR) + 8 constellation star nodes connected with faint telemetry vectors
  drift: scenery pulsation & drift doubled per pulse-idle

props:
  moles: saucer-helmeted alien visitors with glowing antenna beacon and breathing idle scale (scale 1.0f ± 0.04f)
  bombs: sputnik orbital space mines with radial antenna spikes and blinking danger core
  holes: lunar crater airlocks with glowing perimeter telemetry rings

outlines:
  signature: crisp cosmic ink contours
  inkFor: base ratio 0.14f (min 0.8u, max 2.2u)

hud:
  score: futuristic space-bridge telemetry pill with lateral tick flanges
  lives: cosmic plasma spark hearts
  pause: chamfered command station action button

panels_and_buttons:
  cards: bridge command console panel (6u radius with 45-degree chamfer accents and 2.0u shadow)
  buttons: aerospace command stadium buttons with telemetry highlight visor
  chips: orbital frequency selector badges

particles:
  language: stellar plasma sparkles and stardust sparks (diamond starlets with radial tails)
  lifetime: crisp radiant cosmic dissipation

motion:
  signature: pulse-idle breathing (scale ±4%, phase = index * 0.6) on popping moles and menu icons
