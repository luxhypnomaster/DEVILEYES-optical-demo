# UI / VFX — 07, 08.12.2026 (REVIEW)

The archive of artwork is reference material. Integration awaits processed resources
from 09; no source images imported in this change. Preserve source images, separate
art, UI actions, text and mutable values.

- ResourceCues maps actual committed changes in the fictional player's resource
  snapshots to an optional presentation cue. Ordinary regeneration is silent.
  The explicit mana-effect activation flag is reserved for committed effect events.
- ResourceTintView is a non-interactive peripheral color layer, below the HUD;
  bounded opacity, fading, no additive flashes, rate limit, reduced-animation
  preference on API 26+. It stops on pause/menu. It is not connected to formula
  recognition. The current GameWorld has no live WP-07 mutations, so delivery
  of actual events is pending. No artificial damage or resource gains are added.
- CastRingView reads the existing PuzzleClock; it introduces no second cast timer.
  Its provisional position is unchanged. No removal or change of shield resource.
  Final position/visibility requires agreement with 01GI.
- No change to device control, camera analysis, or game rules. Screen effects
  never send hardware commands.
- Proposed color/duration and priorities are preliminary visual choices from 07.
  Test actual event delivery, pause, touch pass-through, visibility and comfort
  during device acceptance. PK-010 remains OPEN.

Tests: actual resource changes vs no change, ordinary mana regeneration, simultaneous
cue priority, bounded fading and clearing. CI and physical results recorded separately.
