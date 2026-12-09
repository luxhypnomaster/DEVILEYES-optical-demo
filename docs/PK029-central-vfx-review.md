# PK-029 — partial central VFX (REVIEW)
07 handoff: https://drive.google.com/file/d/1ee8W0BTvru9Twn9hrFU4PQ6MUNKYPdVp/view
Static source: https://drive.google.com/file/d/1j1HpCnAdIvgwwbZuq6swVDl9O2PyOxYF/view
ZIP SHA256 44cb6db4132649f85f9cc95958cfb44d0ecbfe378c6247219b302b21a8690b56.
Four existing isolated RGBA 400x400, anchor 200,200, Git bytes verified:
- sphere_ref_43.png: a0881d8228e0c237bf33a053861055d4818a08de59ea59bfe3b769f54b406b98
- sphere_ref_37.png: 9062baf5f593eacadd4664f38533c6bd6ef8b5bfda33d0182d94f7ce8697c37b
- sphere_ref_36.png: 265ac5234d1d4c92d8e1065f8a22182e12073a7fee5a83c566c52c9834b82569
- sphere_ref_35.png: 086799a19f191cd0e3473c0cf2bf1b29c6e15c232e2f12beee92e8afd4237255
The other three static alternatives are intentionally not imported.
CentralVfxView is placed after the existing creature scene and before the unchanged ornament, glyphs, timer and personal halo. Noninteractive, fixed centre, inner-circle diameter. The existing final result event triggers a finite 1900ms decorative montage (review timing, independent of the five-second game clock). Failure does not play; new input clears; pause hides/freezes; resume continues. No result or gameplay operations inside rendering. Existing separate full-screen light-effect setting and feedback paths unchanged.
The 67-frame CLIP remains REVIEW, not imported here: approximate alpha and baked geometry traces need cleanup. Do not duplicate its growth/shrink with this static montage. The 17-stage artistic sequence is not complete. Early deformation/vortex and wide final IDs 32/42/30/19 require isolated artwork from 09. No full-screen CORE or video imported. Point fade is not a replacement for the wide final. Device visual/readability/performance acceptance remains open.
