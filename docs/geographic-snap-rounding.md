# Geographic snap rounding

*Design note for phase G5 of [`geographic-operations.md`](geographic-operations.md), 2 December 2026. Status:
implemented in `GeographicSnapRounder` (§13). Corrected 21 December 2026: several proof steps are completed, and
termination is stated as conditional on the accuracy of the anchor construction, which is not certified (§7).
Extended 21 December 2026 (G15) to arcs that end at points that are not sites (§14); the overlay uses that form.
Since 22 December 2026 the anchor construction is certified, and termination is unconditional (§7, R11).*

The overlay (G6) computes crossing points of great elliptic arcs. These have to become lon/lat doubles (*sites*),
and the edges have to be rerouted through them without changing the topology. This note defines such a snap
rounding on the ellipsoid of a geographic CRS. It is modelled on the ideas of S2Builder (sites, a snap radius,
Voronoi-based edge snapping) but differs from it where its argument has gaps (R3 of the plan). The proofs are our
own. All decisions are exact, with the predicates of [`geographic-kernel.md`](geographic-kernel.md).

## 1. Guarantees

Given input chains (lines and rings) whose vertices are lon/lat doubles, the snap rounding returns chains with these
properties:

1. **Vertices.** Every output vertex is a lon/lat double: an input vertex, a crossing site, or an anchor (§6).
   - Input vertices never move.
   - A crossing point moves to its site, within ρ.
   - An anchor lies within ρ_F of the input edge it is added for.
2. **No crossings.** Two output edges meet only at a common vertex, or along a common edge.
3. **Topology.** Every site keeps its side relative to every input edge that it is not snapped onto. Every
   point-in-polygon decision for a site is therefore unchanged.
   - Collapses happen only within distance ρ: a site within ρ of an edge may become a vertex of it, and edges
     within ρ of each other may come to share pieces.
4. **Edge deviation.** Every point of a snapped edge lies within κρ of its input edge, and the other way round,
   with κ = 1.1. This bound is fixed in advance.
5. **Termination.** The procedure ends (§7).
6. **Identity.** Input without crossings, in which no vertex lies within ρ of an edge of which it is not an
   endpoint, is returned unchanged. A vertex inside an edge of another chain (a T-junction) is inserted into that
   edge, even at distance 0.

Constants (in radians of angle between normals; the conversion to ground distance is as in the plan, §3.2):

| Symbol | Meaning | Value |
|---|---|---|
| r_X | crossing construction plus snapping: `CROSSING_ERROR` + `SNAP_RADIUS` | 8.5103·10⁻¹⁶ |
| ρ_F | anchor construction plus snapping: e_β + `SNAP_RADIUS`, e_β ≤ 1.12·10⁻¹⁶ (§9) | 8.52·10⁻¹⁶ |
| ρ | snap radius; requires ρ ≥ r_X and ρ > ρ_F | 1.0·10⁻¹⁵ (≤ 6.4 nm) |
| κρ | edge deviation bound | 1.1·10⁻¹⁵ (≤ 7.0 nm) |

## 2. Setting

Positions are normals, and distances are angles between them: d(p, q) = ∠(p, q).

Fix an input edge e from a to d, of length L < π, with normal n = a × d. Write u(t) for the point of the great
circle of e at **azimuth** t from a, so that e = u([0, L]). A position p then has:
- an azimuth t_p: the azimuth of its projection onto the plane of e;
- a signed **height** h_p, where sin h_p = p̂·n̂;
- a **foot** F_p = u(t_p) = p(n·n) − n(p·n), up to a positive factor. This is a polynomial vector of degree 5.

The **projection** of a site s is q_s = cos h_s · (cos t_s, sin t_s) ∈ ℝ², the projection of ŝ onto the plane of e.
For a point of the great circle,

  cos d(u(t), s) = q_s · (cos t, sin t) = cos h_s cos(t − t_s).  (∗)

In particular d(u(t), s) ≥ |t − t_s| for |t − t_s| ≤ π/2. (Beyond π/2 the inequality reverses: for |t − t_s| = π
and h_s ≠ 0, d = π − |h_s|.) It is used for points within ρ of s, where cos d > 0 gives |t − t_s| < π/2.

**Sites** S are:
- the distinct input vertices;
- the snapped crossing points, `LonLatGrid.snap(EllipsoidConstructions.crossing(...))`;
- anchors, added during the procedure (§6).

Positions with the same normal direction are one site. A fixed total order ≺ on sites (lexicographic on the carried
lon/lat) breaks ties.

## 3. Hot regions and chains

- **Voronoi cell.** V(s) is the set of points nearer to s than to every other site, with ties going to the
  ≺-smallest site. D(p) is the distance from p to its nearest site.
- **Hot region.** H(s) = V(s) ∩ cap(s, ρ). A point p is *hot*, that is, lies in some hot region, exactly when
  D(p) ≤ ρ.
- **Properties.** Hot regions are pairwise disjoint. Each contains its site and is star-shaped from it, and its
  closure is convex (an intersection of closed hemispheres and a cap of radius < π/2). A hot region contains no
  other site.
- **Fixed.** Hot regions do not depend on any edge. This is the essential difference from S2Builder, which builds
  a Voronoi diagram per edge from the sites near that edge.

**Every contact of input edges lies in a hot region.**
- A shared or touching vertex is a site.
- An exact crossing X lies within r_X ≤ ρ of its site, so D(X) ≤ ρ. This stays true when sites are added.
- Overlapping edges are treated in §5.

**The chain of e.** Let J_s = e ∩ H(s), the *hot interval* of s on e. The chain of e is the sequence of the sites s
with J_s ≠ ∅, in the order of these disjoint intervals along e. The snapped edge e′ connects consecutive chain
sites by great arcs, its *chords*. Chain sites are within ρ of e, and a and d are the first and last chain sites.

### Lemma 1 (order)

Let b and c be chain sites with J_b before J_c.

1. f(t) = (q_b − q_c)·(cos t, sin t) has exactly one zero β on e. It lies between J_b and J_c, and f > 0 before
   it.
2. t_b < t_c. Chain order is therefore azimuth order, and distinct chain sites have distinct azimuths.

*Proof.*
- **Part 1.** f = R cos(t − φ) has at most one zero in [0, L], since L < π.
  - f ≥ 0 on J_b and f ≤ 0 on J_c (V(b) and V(c)), so there is a zero between them.
  - f ≡ 0 would mean q_b = q_c: b and c are mirror images in the plane of e, are equally near every point of e,
    and only the ≺-smaller one could be in the chain.
- **Part 2.** In the basis (u_β, v_β), with v_β = u_β turned by +90°, write q_b = (k, y_b) and q_c = (k, y_c),
  where k = cos d(β, b) = cos d(β, c).
  - Since f changes sign from + to − at β, f′(β) = y_b − y_c < 0.
  - **If k > 0,** the azimuth of q_s relative to β is atan2(y_s, k), which increases with y_s, so t_b < t_c.
  - **If k ≤ 0,** take p ∈ J_b. By (∗), |t_b − t_p| ≤ d(b, p) ≤ ρ and t_β − t_p ≥ d(β, b) − ρ ≥ π/2 − ρ. So
    t_b ≤ t_β − π/2 + 2ρ, and symmetrically t_c ≥ t_β + π/2 − 2ρ. ∎

### Lemma 2 (computing the chain)

Only sites with azimuth in [0, L] can win somewhere on e.
- By (∗), a site s with t_s < 0 is strictly farther than a, or than d, from every point of e.
- The same holds for t_s > L, and for t_s = 0 or L with h_s ≠ 0.

The *candidates* are the sites within ρ of e, with azimuth in (0, L), plus a and d.
- A point of e where a site beats a candidate s within ρ of it has that site within ρ, which is therefore also a
  candidate. So J_s computed among the candidates is J_s among all sites.
- The candidate projections lie in the sector [0, L] of angle < π, and every u(t) has a candidate within azimuth
  < π/2. So max_s q_s·u(t) > 0.
- Hence the sites that win somewhere on e are the vertices of the boundary of conv({0} ∪ {q_s}) other than 0.
  They appear in azimuth order (the *envelope*), and a stack scan over the candidates sorted by azimuth finds
  them (Graham's scan with pivot 0).
  - A site whose projection lies inside an edge of that boundary, between x and z, ties with both at their
    bisector point and wins nowhere else. It is a chain site only if ≺ gives it that point; the scan keeps or
    pops it accordingly (the pop test is not strict for it).
  - The pop test for y between x and z is the orientation of q_x, q_y, q_z. By the computation in Lemma 1, it
    has the sign of "y beats x and z at their bisector point".
  - For equal azimuths, keep the larger |q_s|, with ≺ deciding mirror images.
- The chain is the envelope sites whose envelope interval meets cap(s, ρ). This is the *hot test* of §9.

### Lemma 3 (a site below a chord is not a violator)

Let b and c be sites with t_b < t_q < t_c, and suppose q_q lies in the triangle (0, q_b, q_c). Let Z be the point of
the chord b–c at azimuth t_q. Then |h_Z| < |h_q|.

*Proof.*
- Write Q = λq_b + (1−λ)q_c for the point of the segment q_b–q_c at azimuth t_q; then q_q = μQ with μ ≤ 1.
- The unnormalised chord point is z = λb̂ + (1−λ)ĉ, with |z| < 1 (strict convexity of the unit ball). Write
  z = (Q, z_n).
- The claim is z_n²/(|Q|² + z_n²) < 1 − |q_q|². It follows from z_n² < 1 − |Q|² and |q_q| ≤ |Q|. ∎

So only sites that beat b and c at β can lie strictly between e and the chord bc. In the plane this follows from the
convexity of the band around a segment; on the sphere that band is not convex, and a site just beyond ρ can still
beat b and c at β. That is the *chord bulge*: two sites at height h give a chord of length θ whose midpoint has
height h_mid with sin h_mid = sin h / cos(θ/2), about h/cos(θ/2).

## 4. Slivers

For consecutive chain sites b and c, let g_b = sup J_b and g_c = inf J_c. The open *gap* (g_b, g_c) meets no hot
region, so D > ρ on it. The **sliver curve** C_bc is the closed curve [b, g_b] · e[g_b, g_c] · [g_c, c] · [c, b].
Its connectors lie in the closures of H(b) and H(c).

**ES (empty slivers):** no site other than b and c lies on C_bc or has a non-zero winding number with respect to
it. The sphere has no outside, so the winding number is taken relative to a base point away from the sliver: C_bc
lies within κρ + ρ of the arc e[t_b, t_c], and the base point is any point farther than that from it.

### Lemma 4 (the exact test)

ES is equivalent to: no site q with t_b < t_q < t_c lies on the chord, or strictly between e and the chord at its
azimuth.

*Proof.*
- **Changing the connectors.** Replace the connector [b, g_b] by the vertical [b, F_b]; the curve changes by the
  triangle E_b = (b, F_b, g_b).
  - d(g_b, F_b) ≤ d(g_b, b), so E_b lies in the closed cap around g_b through b. Every point of E_b other than b
    lies strictly inside that cap (strict convexity of caps), or E_b is degenerate.
  - Since g_b lies in the closure of V(b), no site is strictly nearer to g_b than b is. So no site other than b
    lies in E_b. The same holds at c.
- **The resulting curve** D_bc consists of two verticals, the chord and e. Its winding number is ±1 exactly between
  e and the chord, at azimuths in (t_b, t_c), and 0 elsewhere off the curve.
- **The verticals.** A site strictly between b and F_b would beat b everywhere on e, by (∗). ∎

**The test for a site q** (all polynomial, no square roots; m = b × c):
- t_b < t_q < t_c, with `compareAlong`;
- s_q = `orientation`(a, d, q) ≠ 0. A site on e in the gap is impossible, since D = 0 there.
- σ, the side of the chord point Z at azimuth t_q:
  - Z = ±(m × (n × q)), and Z·F_q = −(m·n)|q × n|²;
  - so σ = −sign(m·n) · sign((n·n)(m·q) − (n·q)(m·n));
  - m·n ≠ 0, because b and c have different azimuths.
- **Violation** if σ = s_q and sign(m·q) · sign(m·F_q) ≥ 0, where m·F_q = (n·n)(m·q) − (q·n)(m·n). That is, q lies
  on the closed segment from Z to F_q, minus F_q.

## 5. Theorem

**Assume** that every contact of input edges lies in a hot region or on a common overlap, and that ES holds for
every chord. **Then** guarantees 2 and 3 of §1 hold.

*Proof of 2.*
- **The paths.** For a chord bc of e, let P_e = [b, g_b] · e[g_b, g_c] · [g_c, c], a path from b to c. Take chords
  bc of e and pq of f with four distinct sites. Chords that share a site meet nowhere else, because great arcs
  shorter than π meet at most once, or lie on one great circle; then ES excludes a site on the other chord.
- **P_e ∩ P_f = ∅.**
  - Connectors lie in the closures of distinct hot regions. These closures can meet, so one more step is needed.
    Every point of the connector [b, g_b] other than g_b is strictly nearer to b than to any other site, since
    g_b is in the closure of V(b) and V(b) is star-shaped from b. So two connectors of different sites can only
    meet at a common gap end. That point lies on both e and f, so it is a contact, and hot. Its owner under ≺
    then belongs to {b, c} and to {p, q}, which contradicts four distinct sites.
  - Gaps contain no hot points.
  - Two gaps meet only where e and f meet outside hot regions, that is, on an overlap. On an overlap the great
    circles coincide, and so do the hot intervals and chains. The overlap ends at vertices, which are sites on
    both edges. So the chords coincide.
- **Parity.** Suppose bc and pq cross transversally at a single point z. Put everything in general position, and
  write #(X ∩ Y) for the number of intersections.
  - The closed curves C_bc = P_e · [c, b] and C_pq = P_f · [q, p] meet an even number of times. Since
    P_e ∩ P_f = ∅: #([c,b] ∩ P_f) + #(P_e ∩ [q,p]) + 1 ≡ 0 (mod 2).
  - By ES, p and q have winding 0 with respect to C_bc. So [q, p] crosses C_bc an even number of times:
    #(P_e ∩ [q,p]) + 1 ≡ 0, which makes #(P_e ∩ [q,p]) odd.
  - Symmetrically, #([c,b] ∩ P_f) is odd.
  - That gives odd + odd + 1 ≡ 0, a contradiction.
- **Other contacts.** By ES, no site lies in the interior of another chord. So chords meet only at shared
  endpoints, or coincide.

*Proof of 3.*
- For a site q not in the chain of e, the closed curve e · reverse(e′) decomposes into the curves C_bc and closed
  curves [b, inf J_b] · J_b · [sup J_b, b], one per chain site b.
- Each of the latter lies in the convex closure of H(b), which contains no site other than b.
- Hence the winding number of q is Σ winding(C_bc, q) = 0.
- q is not on e′, by ES, and not on e, since a site on e is a chain site. ∎

Guarantee 3 is about sites that the edge is not snapped onto. A site that an edge is snapped onto moves from one
side of the edge to its boundary.

The proof needs only that the regions are fixed, disjoint, star-shaped from their sites, and contain all contacts.
Fixed regions exclude a failure that diagrams built per edge can have in principle. (It is a property of the
design, and is not claimed here as a defect of a particular S2 version.)
- Two edges a few ulps apart resolve a near-tie differently. One snaps to a site, the other does not, and their
  order flips between two shared sites.
- Here this is impossible. Suppose f meets H(s) and e does not, with s on the other side of e. Then the segment
  from s to the point of f in H(s) crosses e, and that point of e lies in the convex H(s).

## 6. Anchors

ES and the deviation bound are enforced by adding sites. A chord bc of e **triggers** if:
- (i) a site violates ES for it (Lemma 4), or
- (ii) its distance from the great circle of e exceeds κρ.

**Test (ii)**, exact and with no square roots:
- the largest value of (p̂·n̂)² on the chord is at an endpoint, (b·n)²/(|b|²|n|²), or at an interior extremum;
- along the chord, p·n is sinusoidal, so it has an interior extremum iff its derivatives at b and c, the signs of
  [m b n] and [m c n], are opposite. Its square there is |m × n|²/(|m|²|n|²), the largest value on the whole
  great circle of the chord;
- compare it with s_κ ≥ sin²(κρ), a double.

**The anchor** for a triggered chord is m = `LonLatGrid.snap`(β̃). Here β = u(β) of Lemma 1 is the point of e
equidistant from b and c, and β̃ is a double vector within e_β = 1.12·10⁻¹⁶ of it (§9). Then
d(m, β) ≤ ρ_F = e_β + r, with r the radius that `snap` checks.

### Lemma 5 (the anchor point is not hot)

If chord bc triggers, then D(β) > ρ.

*Proof.* By Lemma 1, β lies in the closed gap [g_b, g_c]. Suppose D(β) ≤ ρ.
- **β is not in the open gap,** where D > ρ. Say β = g_c; the case β = g_b is symmetric. Then β is in the closure
  of J_c, so c is a nearest site of β, and r = d(β, b) = d(β, c) = D(β) ≤ ρ.
- **The gap is a single point.** D > ρ on the open gap, and by continuity D(g_b) ≥ ρ, D(g_c) ≥ ρ. With
  D(g_b) ≤ d(g_b, b) ≤ ρ and d(β, b) = r ≤ ρ, this gives d(g_b, b) = d(g_c, b) = ρ. But d(·, b) > ρ in between
  contradicts the fact that cap(b, ρ) meets the great circle in an arc. So g_b = β = g_c.
- **The sliver is a small triangle.** C_bc is the triangle (b, β, c) in cap(β, r). Every point of it other than b
  and c lies strictly within r = D(β) of β, so no site lies on or inside it, and ES holds.
- **No bulge.** The chord lies in cap(β, r), within ρ < κρ of the great circle.
- So neither (i) nor (ii) triggers, a contradiction. ∎

### Lemma 6 (separation and progress)

- **Separation.** d(m, s) ≥ D(β) − ρ_F > ρ − ρ_F for every site s present before m.
- **Progress.** After m is added, m is the site nearest β, at distance ≤ ρ_F < ρ. So β ∈ H(m), and the chord bc
  disappears from the chain of e.

Adding a site changes hot regions only within cap(m, ρ). Guarantees 1–4 refer to the final set of sites, for
which the theorem applies once no chord triggers. Crossings stay hot, because D only decreases.

## 7. Termination

- By Lemma 6, all anchors are more than ρ − ρ_F apart from each other and from the other sites.
- They also lie within ρ_F of input edges. Caps of radius (ρ − ρ_F)/2 around them are disjoint, so there are
  finitely many.
- Each round adds an anchor, so the procedure ends.

**The construction of β.** Lemma 6 needs d(m, β) ≤ ρ_F < ρ, that is, a construction of β with a certified error
e_β. No fixed precision gives one: for some pairs of doubles 80 digits are off by 0.7 rad (`geographic-kernel.md`
§4). The construction therefore raises its precision until an exact test certifies the direction within
10⁻²¹ rad, which ends because β exists (Lemma 1: b and c are not mirror images), and then rounds once, so
e_β ≤ u + 10⁻²¹ < 1.12·10⁻¹⁶ for every input. Its input to `snap` is a unit vector, which the window theorem
covers (`geographic-snap-bound.md` §3), so `snap` returns a site within r. Termination is therefore unconditional
(R11 of the plan, done). The separation check of Lemma 6 stays in place as a guard.

The bound this gives is finite but astronomically large. In practice, anchors only arise for sites between ρ and κρ
from long chords, and are rare.

This is the argument that S2Builder's extra sites lack: they can be placed near existing sites. Placing anchors at
points that are not hot (Lemma 5) is what provides the separation. The radius-growth alternative considered during
design (enlarging the cap of the site nearest a violator's foot) also terminates, but only gives an edge-deviation
bound after the run. Anchors give both termination and the fixed bound κρ.

## 8. Bounds

- **Input vertices:** 0. **Crossings:** ≤ ρ, to their site. **Anchors:** ≤ ρ_F from their edge.
- **Chain sites** are within ρ of their edge, and **chords** within κρ of the great circle by (ii). By Lemma 1,
  chords stay inside the azimuth range of the edge.
- So **every point of e′ lies within κρ of e.** Every point of e lies within κρ of e′: points of J_b are within ρ
  of b, and points of a gap are below a chord.

## 9. Exact predicates and constructions

Normalisation enters through |s| = √(s·s). All tests reduce to the sign of A + B√C, with A, B and C polynomials in
the coordinates. This is decided exactly:
- with an `Interval` filter first;
- then with `Summation`: the signs of A and B decide, or else the sign of A² − B²C.

A sum of three terms α√X + β√Y + γ√Z reduces to this form by squaring once more.

- **Envelope test** for sites x, y and z on edge e (Lemma 2):
  sign(|x|[y z n] + |y|[z x n] + |z|[x y n]). This is the orientation of q_x, q_y, q_z, by expansion along the
  column of the norms, with q_s expressed in the basis (a, n × a) of the plane of e.
- **Interval test** for whether F_s lies in the envelope interval of s: s is not farther than its neighbour t from
  F_s, that is, (F_s·s)|t| − (F_s·t)|s| ≥ 0.
- **Hot test** for envelope site s with neighbours t and u:
  - If F_s lies in the interval, the test is (s·n)² ≤ sin²ρ |s|²|n|².
  - Otherwise, with u the neighbour on the side of F_s: the bisector point z = n × (s|u| − u|s|) lies within ρ of
    s. Since z·s = |s|[n s u], this is
    [n s u]² ≥ c·(X + √(SU)·Y), with S = |s|², U = |u|², c = 1 − sin²ρ,
    X = 2|n|²SU − U(n·s)² − S(n·u)² and Y = 2(n·s)(n·u) − 2|n|²(s·u). The degree is 8; 16 after squaring.
- **ES test** (Lemma 4) and **bulge test** (§6): polynomial, of degrees 7 and 8.
- **Anchor construction:** β ∥ ±n × (b|c| − c|b|), with the sign that puts it on e, decided exactly. It is
  computed in `BigDecimal` (anchors are rare), exact apart from the square roots |b| and |c|, whose precision is
  raised from 80 digits until the error of the direction is certified below 10⁻²¹ rad, and rounded to a double
  vector once: e_β ≤ 1.12·10⁻¹⁶ (`geographic-kernel.md` §4). Doubles do not suffice: for nearby b and c,
  b|c| − c|b| cancels to size ≈ ρ, and for some pairs to far less.

The radii are defined by their thresholds: sin²ρ and s_κ are doubles, rounded in the safe direction, and are used
as exact rationals. c = 1 − sin²ρ is not a double (it would round to 1); it is formed exactly, as an interval and
as a `Summation`.

## 10. Algorithm

1. **Crossings:** contacts from `EdgeContacts`, crossing sites from `LonLatGrid.snap(crossing(...))`, then
   deduplicate the sites. Pairs of edges with a vertex of the same factors are not classified: they meet only in
   that vertex, or lie on one great ellipse, and do not cross.
2. **Chains.** For each edge:
   - the candidates are the sites within ρ of it (`BoxTree`, then `compareEdgeDistance`), restricted to azimuths in
     (0, L) and sorted by azimuth with `compareAlong`;
   - the envelope is built with a stack scan and the envelope test;
   - the hot test selects the chain.
3. **Triggers.** For each chord:
   - test (ii);
   - if it passes, the chord lies within κρ of e, so test (i) against the sites found by a κρ box query.
   - Add the anchor of the first triggered chord, one anchor at a time, so that each is computed from the current
     sites (Lemma 6).
   - Recompute the chains, and re-test the chords, of the edges within κρ of the new anchor. An anchor can itself
     violate ES for another chord.
   - Repeat until no chord triggers.
4. **Output** the chains with the origin edge of each vertex. An exact post-check of guarantee 2 throws
   `IllegalStateException`. It is unreachable by §5. Most of the pairs it meets are consecutive edges, which share
   a vertex x; with u and w their other ends, they meet only in x when [x u w] ≠ 0, so one orientation settles them,
   and only the others are classified with `edgeIntersection`. `GeographicSnapRounderTest` gives the check edges
   that fold back on a meridian, the equator and another great ellipse, a crossing and common edges; making the
   orientation skip the pairs with [x u w] = 0, or all pairs with a common vertex, fails that test.

Without crossings or near-coincidences, every chain is {a, d}, nothing triggers, and the output equals the input
(guarantee 6).

## 11. Differences from S2Builder

- **Hot regions** are global and fixed. S2Builder evaluates its Voronoi diagram per edge, on the sites near
  that edge; §5 describes the order flip that fixed regions rule out by construction.
- **Input vertices never move.** S2Builder merges sites that are closer than the snap radius.
- **Extra sites** are placed only at points that are not hot (bisector points in gaps). This gives separation, and
  therefore a termination proof (§7). It also covers the spherical chord bulge exactly, with no margins.
- **Every decision is exact**, including the Voronoi decisions, which need square roots of |s|².
- **The deviation bound** κ = 1.1 is enforced by trigger (ii), not assumed.

## 12. Verification

- **`SnapPredicatesTest`:** the new predicates against BigDecimal references at 300 digits that use the geometric
  definitions, on near-ties ([`geographic-kernel.md`](geographic-kernel.md) §6).
- **`GeographicSnapRounderTest`:** exact property checks on every output:
  - output edges meet only in shared vertices or along shared edges;
  - every vertex is a grid position, and the input vertices are kept, in order;
  - every vertex lies within ρ of its input edge, and every chord within κρ;
  - every site keeps its side relative to every snapped edge, at its azimuth.
- **Configurations in `GeographicSnapRounderTest`:**
  - identity on input without contacts;
  - shared crossing sites;
  - three edges crossing at the pole and three at the antimeridian;
  - a site at 1.02ρ below a 40° chord between sites at 0.99ρ, which must get an anchor because the site's own edge
    would otherwise cross the snapped edge;
  - a 100° edge whose chord would rise to 1.29ρ, which must get an anchor;
  - near-parallel edges 10⁻¹⁶ to 10⁻¹³ rad apart;
  - pencils of edges through nearly one point;
  - random rings with many crossings.
- **Stress runs (scratch, not in the suite):** 16 000 random configurations around long edges, all passing the
  property checks:
  - sites placed exactly at heights between 0.85ρ and 1.3ρ;
  - near-parallel companions;
  - crossing lines.

  The bulge mode alone produced 1 253 anchors, at most 2 per configuration; no cascade went further.

## 13. Implementation

`org.geolatte.geom.cga.geographic.GeographicSnapRounder` (internal, for G6) follows §10:
- **Input:** a list of chains of `NVector`s and, for the overlay, a list of isolated points.
- **Output:** per chain the snapped vertices, and per vertex the input edge it lies on and its site index.

Isolated points are sites like input vertices: they never move, and edges snap onto them. The proofs are about the
set of sites, whatever their origin, so the guarantees of §1 hold for points as well
([`geographic-overlay.md`](geographic-overlay.md), §2).

**Kernel.** The predicates of §9 are in `SnapPredicates`, the exact signs with square roots in `RootSigns`, and the
anchor construction is `EllipsoidConstructions.bisector`.

**Constants.** sin²ρ = 10⁻³⁰, sin²(κρ) = 1.21·10⁻³⁰, and a separation check at sin² = 2.1·10⁻³²
(1.449·10⁻¹⁶ < ρ − ρ_F). Arcs (§14) can also be rounded to a fixed grid of longitudes and latitudes, with the
radii of that grid ([`geographic-fixed-grid.md`](geographic-fixed-grid.md), §10).

**Details beyond §10:**
- **Known contacts.** The two edges of a crossing, and the endpoints of an edge, are registered as within ρ
  without a predicate. The bounds of §1 prove it, and for short edges the filters cannot decide distances of
  order 10⁻¹⁵.
- **Envelope ties.**
  - The scan pops y between x and z when the envelope test is negative.
  - When it is zero, y owns only the equidistant point, and it is popped unless it precedes x and z in the tie
    order.
  - The hot test then treats such a site as owning a single point.
- **Distance filter.** Before the exact test of a site against the κρ band of an edge, a floating point filter
  rejects sites that are certainly farther than κρ from the edge's great circle. The computed normal a × d has an
  error below 2√2 u |a||d|, which tilts its plane by at most τ = 6·10⁻¹⁶ |a||d| / |n|. A computed sine above
  τ + 2.1·10⁻¹⁵ therefore exceeds κρ.
  - Checked against the exact predicate on 2·10⁶ random cases (edges of 10⁻¹² to 10 degrees, offsets of 10⁻¹⁶ to
    10⁻¹³ rad): no wrong rejection.
  - It saves about a quarter of the time when edges of different chains run close together.
- **Hot test at an end of the interval.** At the distance ρ exactly, the site must own the end by the tie order.
- **Anchors one at a time.** The worklist adds one anchor at a time, and re-queues the edges within κρ of it. So
  each anchor is computed from the current set of sites, as Lemma 6 assumes.
- **Run-time guards of the proofs.**
  - Each anchor is checked against the sites near its edge for the separation of Lemma 6.
  - The output is checked for edges that meet in their interiors (§5).

  Both throw `IllegalStateException`. Neither has been seen.

**Timings** (one machine, plain loop, after warm-up):

| Input | Crossings | Time |
|---|---|---|
| two wavy rings of 1 000 vertices | 18 / 70 | 9 ms |
| two wavy rings of 10 000 vertices | 18 / 654 | 17 / 33 ms |
| two wavy rings of 100 000 vertices | 18 / 6 524 | 169 / 448 ms |

For comparison, relate on two overlapping 100 000-vertex polygons takes 173 ms. Finding the crossings and checking
the output, each a self-join of the box tree, take 40–50 % of the time (about 30 ms each with 18 crossings, and 81
and 68 ms with 6 524). The output check could become optional once G6 has its own validity checks.

## 14. Arcs between junctions (G15)

The overlay selects its result on the exact arrangement of its operands, and rounds only what it selects
([`geographic-overlay.md`](geographic-overlay.md), §2). What it selects is not a set of whole edges. A selected
part of an edge can start and end at a crossing point, which is not a position with double coordinates. §1 to §10
assume that an edge starts and ends at sites. This section removes that assumption. Chains of whole edges (§13) are
the special case without junctions; the buffer still uses them.

### 14.1 Arcs, junctions and owners

An **arc** g is the part of an input edge e = a→d between two of its points, its **ends**, in the direction of e.
An end is one of:
- a **vertex:** a position given by doubles. It is a or d, or a vertex of another chain that lies on e. In the last
  case the arc is given with that vertex in the place of a or d. That is the same great ellipse, exactly, since
  the vertex lies in the plane of e by an exact test;
- a **junction:** a point of e where another plane cuts it. It is the crossing point with another edge, or the
  quarter point of §14.4. A junction X is an exact vector whose components are polynomials in the input, not a
  position with double coordinates.

Arcs meet only at their ends: at vertices that are the same position, or at the same junction. The exact
arrangement provides this, because its edges are open and pairwise disjoint, and coinciding parts of input edges
are one edge.

**Sites** are:
- the vertices at the ends of arcs, and the selected isolated points;
- one **candidate** per junction, c_X = `LonLatGrid.snap`(`EllipsoidConstructions.round`(X));
- anchors (§6).

`round` divides the exact vector by the absolute value of its largest component and rounds each quotient to the
nearest double. Each component has a relative error of at most u, so the direction is within e_X =
`CROSSING_ERROR` of X, and d(X, c_X) ≤ r_X ≤ ρ as for a crossing site in §1. The result depends on the ray of X
only. Two pairs of edges that cross in the same point give exact vectors that differ by a positive factor, and
the same candidate. (The construction of §1 to §13 scaled by a power of two instead, which leaves a factor in
[1, 2) that can change the rounding. `EllipsoidConstructions.crossing` now uses `round` as well.)

Hot regions are those of §3, for this set of sites. They are fixed and do not depend on any arc.

**The owner** o(X) of a junction is the site nearest to X, with ties broken by ≺. Since d(X, c_X) ≤ ρ, D(X) ≤ ρ
and X ∈ H(o(X)). The owner is usually the candidate, but another site can be nearer: a vertex, the candidate of a
junction nearby, or an anchor. A vertex is its own owner.

**The chain** of an arc g is defined as in §3, with g in the place of e: the sites s with J_s = g ∩ H(s) ≠ ∅, in
the order of these intervals along g. Its first site is the owner of the start of g and its last site the owner
of its end. The snapped arc g′ connects consecutive chain sites by chords.

**Connected.** All arcs at a junction X have o(X) as the end of their chain. Selected parts that meet in X in the
exact arrangement therefore meet in o(X) in the output.

**Collapse.** If both ends of g have the same owner b, the chain is b alone, and g has no snapped edge. Both ends
lie in H(b), whose closure is convex, so every point of g is within ρ of b and has b as a nearest site. If
another site s owned a point of g by the tie order, the intervals would be ordered J_b, J_s, J_b, and f of Lemma 1
would have two zeros on g.

### 14.2 What changes in the proofs

G5 uses in five places that a and d are sites at which the chain starts and ends. Write X₀ and X₁ for the ends of
g, at azimuths t₀ < t₁, and b₀ = o(X₀), b₁ = o(X₁), which are different unless g collapses.

**(a) Lemma 1** holds as it stands for an arc shorter than π. It is a statement about intervals J_b and J_c on g.

**(b) Lemma 2, the candidates.** G5 takes the sites with azimuth in (0, L), because a and d beat every site beyond
them. Now b₀ and b₁ can lie slightly beyond the ends: by (∗), t_b₀ ≥ t₀ − ρ and t_b₁ ≤ t₁ + ρ.
- **Candidates:** b₀, b₁ and the sites at a height of at most ρ above the plane of e whose azimuth lies strictly
  between t_b₀ and t_b₁. By Lemma 1, every other chain site is one of these.
- **A site at the azimuth of b₀** is not a candidate. With a larger |h| it is farther than b₀ from every point of
  the great ellipse, by (∗). With the same |h| it is the mirror image of b₀, ties with it everywhere, and loses
  every tie, because b₀ won the tie at X₀. A smaller |h| would make it nearer to X₀ than its owner.
- **J_s among the candidates is J_s among all sites.** At a point of g where some site beats a candidate s that is
  within ρ of that point, the winner is within ρ too. The point is hot, its owner is a chain site, and so a
  candidate.
- **The sector.** The candidate projections lie in the sector [t₀ − ρ, t₁ + ρ]. It has an angle below π if
  |g| + 2ρ < π. This is the condition that fails for an arc close to a half turn (§14.4).
- **Positive envelope.** Every u(t) of g has b₀ or b₁ within an azimuth of |g|/2 + ρ < π/2.
- **The scan.** b₀ and b₁ have the extreme azimuths among the candidates, so they are vertices of the boundary of
  conv({0} ∪ {q_s}), and the stack scan runs with them in the roles of a and d. b₀ wins at X₀ and b₁ at X₁, by
  the definition of an owner. The envelope interval of a site strictly between them therefore lies inside g, and
  its hot test is that of §9, unchanged.
- **In the code,** a site is attached to an arc with a junction by its height above the plane of e, not by its
  distance to the edge, and `process` selects by azimuth between the two owners.

**(c) A chain of two sites.** In G5 the chain (a, d) is the edge itself, and nothing is tested. The chord (b₀, b₁)
of an arc with a junction is not the arc. Triggers (i) and (ii) of §6 apply to it as to any chord.

**(d) Lemma 4, the test ES.** For the first chord b₀c with t_b₀ < t₀, the vertical [b₀, F_b₀] meets the great
ellipse before X₀, so D_bc runs along the great ellipse beyond the arc. The proof holds as written. It excludes a
site q on the great ellipse inside the gap. A site q on it with t_b₀ < t_q ≤ t₀ is impossible as well: d(X₀, q) =
t₀ − t_q < t₀ − t_b₀ ≤ d(X₀, b₀) by (∗), so q would be nearer to X₀ than its owner. The same holds at X₁.
- **Where violators are.** The closed curve C_bc lies in the band of height κρ around the great ellipse: its
  connectors have heights between h_b and 0, its chord at most κρ by (ii), and the arc 0. Its azimuths lie in
  [t_b, t_c]. So a violator has a height of at most κρ and an azimuth strictly between t_b and t_c. For the first
  chord that range starts before X₀, which is why sites are attached by height.

**(e) The theorem.** Its hypothesis is that every contact lies in a hot region or on a common overlap.
- A contact of two arcs is a common end. A vertex is a site. A junction X has D(X) ≤ ρ.
- There are no overlaps. The case of two gaps that meet does not occur.
- The proof of guarantee 2 then holds as written, with the paths P_g = [b, g_b] · g[g_b, g_c] · [g_c, c].
- **Guarantee 3.** The closed curve g · [X₁, b₁] · reverse(g′) · [b₀, X₀] decomposes into the slivers C_bc and one
  closed curve per chain site b, inside the convex closure of H(b). For b₀ that curve is
  [b₀, X₀] · g[X₀, sup J_b₀] · [sup J_b₀, b₀]. So a site that is not in the chain of g has winding number 0 with
  respect to this curve. Around a closed cycle of arcs the connectors [X, o(X)] cancel, because the two arcs at X
  use the same owner. Hence a site keeps its side of every snapped cycle that does not pass through it.

**(f) The bound of §8.** Chain sites are within ρ of g, since each has a hot point on g. Chords are within κρ of
the great ellipse by (ii).
- A point z of the first chord with azimuth below t₀ lies between b₀ and the point w of the chord at azimuth t₀.
  A cap around X₀ is convex, so d(z, X₀) ≤ max(d(b₀, X₀), d(w, X₀)) ≤ max(ρ, κρ) = κρ. The same holds at X₁.
- So **every point of g′ lies within κρ of g itself,** ends included, and every point of g within κρ of g′, as
  in §8. The bound is per arc: nothing outside the selection enters it.

**(g) Anchors.** Lemma 5 and Lemma 6 hold as written: β lies in a closed gap of g. One thing is new. A site that
is added can become the owner of a junction, if it is nearer than the current one. The owner is then determined
again, and the chains of all arcs at that junction are computed again. The theorem applies to the final set of
sites, with the owners for that set.

**(h) Termination.** Candidates are added once, before the procedure starts: one per junction, and at most one
more per arc (§14.4). Anchors are separated as in §7, with the certified e_β. An anchor causes finitely
many arcs to be computed again.

### 14.3 Only the selection counts

**Claim.** The output is determined by the list of arcs, each as its great ellipse with its two ends, and the list
of points. Geometry of the operands that is not selected does not enter, in particular the parts of an edge
beyond the ends of an arc.

- **Sites.** Vertices and points are given. A candidate is a function of the ray of its junction (§14.1). A
  quarter point is a function of the start of its arc and the great ellipse (§14.4).
- **Hot regions, owners and chains** are functions of the sites and of the arcs as point sets. The predicates take
  the edge a→d to name the great ellipse and its direction. They are exact, so two edges on the same great
  ellipse give the same answers.
- **Order.** Arcs are processed in the order of the list, lowest index first, whenever several are waiting. The
  box tree that finds the arcs near a site is built on the whole edges, and its order of reporting does not
  matter.
- **Anchors** are a function of the great ellipse and of the two sites. Another edge of the same great ellipse,
  in either direction, has the normal λn, so `bisector` makes the same exact decisions, at the same precision, on
  the vector λṽ exactly, and the correctly rounded components of its unit vector are the same doubles
  (`geographic-kernel.md` §4). (Until 22 December 2026 the construction used a fixed 80 digits, whose last places
  could differ between such edges, and this step was open.)

So discarded geometry cannot join components of the result, add vertices to it, or bend it. The price is that the
proofs of §1 to §10 had to be extended as in §14.2.

### 14.4 Arcs of a quarter turn or more

(b) needs |g| + 2ρ < π. An edge may have any length below π. The edge from (−179.951 0) to
(0.04900000000000659 0) is 6.6·10⁻¹⁵ degrees short of a half turn. Cut just before its end, the remaining arc
has an end whose owner can lie at the antipode of the start, or beyond it. Then the azimuth order of the
candidates is not defined, and neither is the chord between the two owners.

**Rule.** An arc with a junction at an end, from P to Q with P·Q ≤ 0, is cut in two at M = n × P, with n = a × d.
M is the point of the great ellipse a quarter turn after P. It is a junction, with a candidate and an owner, and
both parts end at o(M).
- The first part has length π/2, and the second |g| − π/2 < π/2.
- After the cut every arc with a junction at an end is at most a quarter turn long, and (b) holds with a wide
  margin.
- An arc between two vertices is not cut. G5 applies to it as it stands, for every length below π.
- M depends on P and on the direction of the great ellipse, not on a or d.

The candidate of M is added whether M is hot or not. It is not separated from the other sites, and need not be:
there is at most one per arc, so §7 is not affected.

**In the code,** the sign of P·Q is exact (`dotSign`), after a filter in doubles: an edge with â·d̂ > 0.02 is
shorter than a quarter turn, and so are its arcs. For an arc with a junction, the sites are taken from those
within 60° of its middle. Every site within κρ of an arc of at most a quarter turn is within 45° of the middle,
and any two sites within 60° of it are less than a half turn apart, which `compareAlong` requires.

### 14.5 Predicates and constructions

| Name | Content |
|---|---|
| `EllipsoidConstructions.crossingVector` | the exact vector s (a × b) × (c × d) of a crossing point, degree 4 in the components |
| `EllipsoidConstructions.quarterVector` | the exact vector (a × b) × p |
| `EllipsoidConstructions.round` | an exact vector to doubles, as a function of its ray |
| `EllipsoidPredicates.compareDistances(x, a, b)` | for an exact vector x: the sign of (x·b)²\|a\|² − (x·a)²\|b\|², when both products are positive |
| `EllipsoidPredicates.dotSign` | the sign of the product of two exact vectors |

`compareDistances` decides the owner. It has no filter, and is evaluated only when a second site is within reach
of a junction. Reach is decided in doubles: a site whose unit vector is farther than 4·10⁻¹⁵ (as a chord) from that
of the rounded junction is farther than ρ from the junction. The unit vectors are within 3·10⁻¹⁶ of their
directions and the rounded junction within e_X of X, which leaves a margin of 2·10⁻¹⁵. In the common case the
candidate is the only site within reach, and it is the owner without any exact arithmetic.

### 14.6 Open steps

- **Anchor accuracy,** and with it termination: done (§7, R11).
- **Anchors as a function of the great ellipse:** done (§14.3).
- **The grid search** of `LonLatGrid.snap`: done. The window theorem covers every vector `snap` receives: it
  carries a lon/lat, and is returned unchanged, or passed the range check of the `NVector` constructor
  (`geographic-snap-bound.md` §3). It rests on the assumptions A1–A3 about `StrictMath`; `snap` verifies the
  position that it returns exactly, and throws otherwise, so a candidate that is used is within r_X whatever
  they are.
- The exact check of the output (§13) stays in place. It verifies guarantee 2 on every result.

### 14.7 Verification

`GeographicSnapRounderTest`, on arcs:
- four arcs at a crossing end at one site, within ρ of both edges;
- **owners:** 324 crossings about halfway between two grid positions that are sites. The end of every arc is
  the site that exact rational arithmetic finds nearest to the crossing point. In part of the cases that is not
  the candidate;
- an arc between two junctions with one owner collapses, and its neighbours meet there;
- an arc of nearly a half turn to a junction is cut a quarter turn from its start, also between two junctions,
  and the result does not depend on where the edge starts.

`GeographicOverlayTest` covers the same through the operations (`geographic-overlay.md` §8). A stress run outside
the suite applied the four operations to 4,000 pairs of polygons: random stars, copies moved by 10⁻¹⁵ to 10⁻⁹
degrees, and polygons at latitude 85. Every result was valid, the output check never failed, and the areas
satisfied |A ∪ B| + |A ∩ B| = |A| + |B| within 2.4·10⁻¹⁴ of the total.
