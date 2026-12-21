# Exact-answer CGA test datasets (v1)

These JSON Lines files are copied **unchanged** from a separate GNU Octave project that generates test problems
with exact answers for planar computational geometry on IEEE 754 binary64 inputs. Do not edit them by hand:
regenerate them in the Octave project and copy them again.

```sh
octave-cli -qf --eval 'generate_orientation2d ()'
octave-cli -qf --eval 'generate_line_intersection2d ()'
python3 tests/test_orientation2d.py          # independent exact-rational verification
python3 tests/test_line_intersection2d.py
```

Every coordinate is the 16-digit hexadecimal bit pattern of a binary64 value, most significant digit first
(`3ff0000000000000` is 1.0), so the inputs are reproduced exactly.

| File | Cases | Record | Expected answer |
| --- | ---: | --- | --- |
| `orientation2d.jsonl` | 84 | `{id, points: [A, B, C], expected_sign}` | sign of (B − A) × (C − A): +1 counterclockwise, −1 clockwise, 0 collinear |
| `line_intersection2d.jsonl` | 112 | `{id, lines: [[A, B], [C, D]], kind, intersects, point}` | `kind` is `unique`, `parallel` or `coincident`; `point` is the exact intersection of the two *infinite* lines as reduced fractions `"num/den"` (empty unless unique) |

They are used by `OrientationDatasetTest` and `LineIntersectionDatasetTest` in `org.geolatte.geom.cga.exact`,
which explain the case families.
