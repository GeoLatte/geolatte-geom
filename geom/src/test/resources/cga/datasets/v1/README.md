# Exact-answer CGA test datasets (v1)

These JSON Lines files are copied **unchanged** from a separate GNU Octave project that generates test problems
with exact answers for planar computational geometry on IEEE 754 binary64 inputs. Do not edit them by hand:
regenerate them in the Octave project and copy them again.

```sh
octave-cli -qf --eval 'generate_orientation2d ()'
octave-cli -qf --eval 'generate_segment_intersection2d ()'
octave-cli -qf --eval 'generate_polygon_moments2d ()'
octave-cli -qf --eval 'generate_incircle2d ()'
octave-cli -qf --eval 'generate_circumcenter2d ()'
octave-cli -qf --eval 'generate_point_segment_distance2d ()'
octave-cli -qf --eval 'generate_rounding_cell2d ()'
octave-cli -qf --eval 'generate_grid_cell2d ()'
octave-cli -qf --eval 'generate_grid_round ()'
octave-cli -qf --eval 'generate_grid_crossing2d ()'
octave-cli -qf --eval 'generate_ring_orientation2d ()'
octave-cli -qf --eval 'generate_length_sum2d ()'
octave-cli -qf --eval 'generate_exact_sum ()'
python3 tests/test_orientation2d.py          # independent exact-rational verification
python3 tests/test_segment_intersection2d.py
python3 tests/test_polygon_moments2d.py
python3 tests/test_incircle2d.py
python3 tests/test_circumcenter2d.py
python3 tests/test_point_segment_distance2d.py
python3 tests/test_rounding_cell2d.py
python3 tests/test_grid_cell2d.py
python3 tests/test_grid_round.py
python3 tests/test_grid_crossing2d.py
python3 tests/test_ring_orientation2d.py
python3 tests/test_length_sum2d.py
python3 tests/test_exact_sum.py
```

Every coordinate is the 16-digit hexadecimal bit pattern of a binary64 value, most significant digit first
(`3ff0000000000000` is 1.0), so the inputs are reproduced exactly.

| File | Cases | Record | Expected answer |
| --- | ---: | --- | --- |
| `orientation2d.jsonl` | 84 | `{id, points: [A, B, C], expected_sign}` | sign of (B − A) × (C − A): +1 counterclockwise, −1 clockwise, 0 collinear |
| `segment_intersection2d.jsonl` | 152 | `{id, segments: [[A, B], [C, D]], kind, intersects, proper, points}` | `kind` is `point`, `overlap` or `disjoint` for the two closed segments; `proper` is true for a single shared point that is not an endpoint; `points` holds the exact shared point, or the two ends of the shared sub-segment, as reduced fractions `"num/den"` |
| `polygon_moments2d.jsonl` | 184 | `{id, rings: [{hole, points}], area, area_sign, centroid}` | `area` is Σ \|A(shell)\| − Σ \|A(hole)\| (rings with zero signed area count for nothing), `centroid` the centroid of that area, both as reduced fractions `"num/den"`; `centroid` is empty when the area is zero |
| `incircle2d.jsonl` | 432 | `{id, points: [A, B, C, D], expected_sign}` | sign of the determinant with rows (x, y, x² + y², 1): for counterclockwise A, B, C +1 inside, −1 outside, 0 on their circle |
| `circumcenter2d.jsonl` | 90 | `{id, points: [A, B, C], collinear, center}` | the exact centre of the circle through A, B, C as reduced fractions `"num/den"`; empty when they are collinear |
| `point_segment_distance2d.jsonl` | 202 | `{id, segment: [A, B], point, squared_distance, dot_a, dot_b}` | the exact squared distance of P to the closed segment AB as a reduced fraction `"num/den"`, and the signs of (P − A)·(B − A) and (P − B)·(B − A) |
| `rounding_cell2d.jsonl` | 170 | `{id, segment: [A, B], cells, intersects, order}` | whether the closed segment meets the rounding cell of each double point (the points that round to it, ties to even), and the indices of the cells it meets in the order in which it enters them |
| `grid_cell2d.jsonl` | 58 | `{id, size, segment: [A, B], cells, intersects, order}` | the same for the cells [(i − ½) g, (i + ½) g) × [(j − ½) g, (j + ½) g) of a grid with decimal cell size g (`size`), given by their representatives, the doubles nearest (i g, j g) |
| `grid_round.jsonl` | 140 | `{id, size, value, index, representative}` | the index floor(v / g + ½) of the cell containing the value, as decimal text, and the cell's representative |
| `grid_crossing2d.jsonl` | 88 | `{id, size, segments: [[A, B], [C, D]], index, point}` | the indices of the cell containing the exact crossing point of the two segments, and the cell's representative |
| `ring_orientation2d.jsonl` | 181 | `{id, ring, closed, area, sign}` | the exact signed area of the closed polyline through the positions (`closed`: the last repeats the first) as a reduced fraction `"num/den"`, and its sign: +1 counterclockwise, −1 clockwise, 0 for zero area |
| `length_sum2d.jsonl` | 70 | `{id, path, length, squared_length, rounded}` | the sum of the segment lengths, correctly rounded (ties to even); exactly as `"num/den"` in `length` when rational, else the squared length of the single segment in `squared_length` |
| `exact_sum.jsonl` | 137 | `{id, terms, value, sign, exponent, rounded}` | the exact value of the sum of the products of the factors of each term, as a reduced fraction `"num/den"`, its sign and exponent, and the value correctly rounded (ties to even, −0 for an underflowing negative value) |

They are used by `OrientationDatasetTest`, `SegmentIntersectionDatasetTest`, `PolygonMomentsDatasetTest`,
`InCircleDatasetTest`, `CircumcenterDatasetTest`, `PointSegmentDistanceDatasetTest`,
`RoundingCellDatasetTest`, `GridCellDatasetTest`, `RingOrientationDatasetTest`, `LengthSumDatasetTest` and `ExactSumDatasetTest` in `org.geolatte.geom.cga.exact.datasets`, which explain the case families.
