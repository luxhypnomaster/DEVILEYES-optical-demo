# WP-05 — isolated virtual puzzle catalog (REVIEW)

This draft implements only pure data and recognition for fictional spell formulas.
No connection to the existing optical demo, camera frames, torch, device actions
or real objects is made. The main activity remains unchanged.

- The catalog contains 12 one-principle formulas and completed costs 7/12.
- A closed figure consists of five distinct nodes plus an explicit closure;
  the closure is not a paid node. Both directions and all rotations are accepted.
- The caller supplies figure boundaries and the known-spell set. The UI handling
  of repeated touches and the boundary between two figures remain unresolved.
- No cast completion, resource mutation, audio, animation, or game-world effects
  are performed. The result is a fictional identifier, not an action dispatcher.
- WP-02 and WP-03 integration, the WP-06 timer and WP-07 effects are not delivered.
- Run existing Android CI for compilation, unit tests and lint. An APK from this
  branch still shows the original demonstration, not MVP-01.1 or WP-05 gameplay.
