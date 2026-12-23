# Proposed optimization: the crossings and the output check of the snap rounding

*Proposal, 23 December 2026. Status: not implemented. The kernel and the snap rounding are already complex, and this
would add to them; the note keeps the design, the proof obligations and the measurements of a prototype for when the
speed is wanted. The prototype made the buffer of noisy input 15–19 % faster and that of a smooth line 21 %, with
the same results to the bit.*

The two parts are independent. Part 1 (§2) is small and needs no new arithmetic. Part 2 (§3) is a new filtered
stage for the crossing construction, with its own error analysis.

## 1. Where the time goes

Profiles at steady state of the buffers of [`geographic-buffer.md`](geographic-buffer.md) §6, after the static
filters of the snap rounding ([`geographic-kernel.md`](geographic-kernel.md) §3.5):

| Share of the buffer | 1k-vertex noisy line, no simplification (60 ms) | 1k-vertex smooth line (0.68 ms) |
|---|---|---|
| exact orientations in the check of the output | 4.7 % | — |
| crossing construction (`EllipsoidConstructions.crossing`) | 8.0 % | 16.3 % |
| of which the two exact determinants | 4.8 % | 9.2 % |
| of which the `BigInteger` rounding of the quotients | 1.2 % | 2.5 % |

- **The check** (`GeographicSnapRounder.check`, [`geographic-snap-rounding.md`](geographic-snap-rounding.md) §10
  step 4) settles a pair of edges with a common vertex x and other ends u and w by one orientation [x u w]. Most such
  pairs are consecutive edges of one output chain. Their vertices are sites within the snap radius of one input
  edge, so [x u w] is a height of 10⁻¹⁵ to 10⁻¹⁸ rad times an edge length. Neither the static filter nor the
  normal-based stage decides it, and it goes to `Summation`.
- **The crossing** is computed exactly as [abd] c − [abc] d with `Summation`, divided by its largest component, and
  each quotient correctly rounded ([`geographic-kernel.md`](geographic-kernel.md) §4). That takes about 2.4 µs on
  random crossings, and 1.2 µs on those of the noisy buffer. The snap rounder constructs one for every crossing of
  the offset curves, and the offset curve one for every inside join.

## 2. Part 1: the check, by the angle between the edges

**Lemma.** Let x–u and x–w be edges (x × u ≠ 0, x × w ≠ 0). If (x × u)·(x × w) < 0, the edges meet only in x.

*Proof.* A common point other than x is p = αx + βu = γx + δw with β > 0 and δ > 0 (p ≠ x up to a positive factor;
β = 0 or δ = 0 would make u or w a multiple of x). Then x × p = β(x × u) = δ(x × w), so
(x × u)·(x × w) = (β/δ)|x × u|² > 0. ∎

For consecutive edges that continue in the same direction, (x × u)·(x × w) is about −|x × u||x × w|, far from 0.
The filter computes n = `normal(x, u)` and m = `normal(x, w)` with their component bounds e and f
([`geographic-kernel.md`](geographic-kernel.md) §3.4), and g = fl(n̂·m̂). By the rule for two normals of §3.5 there,

  |g − N·M| ≤ Σ|n̂ᵢ|fᵢ + Σeᵢ(|m̂ᵢ| + fᵢ) + 3.001u Σ|n̂ᵢm̂ᵢ| + η,

multiplied by 1 + 2⁻⁴⁵ for its own rounding. If g is below minus that bound, the pair is settled. Otherwise, or for
vectors without exact errors (`hasErrors()` false), the check continues with the orientation as now. The filter is
only a shortcut, so it needs no exact stage, and it cannot change a result: the check throws or does not throw as
before.

**Measured** (prototype, 23 December 2026). The shortcut settles 63,355 of the 80,884 pairs with a common vertex in
the unsimplified 1k-vertex noisy line, 56,608 of 72,934 in the 2k-vertex ring, and all 307 in the smooth line. Best
of 8 s at steady state:

| Input | Now | With the shortcut |
|---|---|---|
| 1k-vertex noisy line, d 1 km | 13.3 ms | 12.6 ms |
| the same, no simplification | 61.8 ms | 58.1 ms |
| 2k-vertex noisy ring, d 1 km | 60.8 ms | 57.6 ms |
| 1k-vertex smooth line, d 100 m | 0.68 ms | 0.69 ms |

**In the code:** a method of about 15 lines in `SnapFilter`, one line in `check`, and a test that the filter agrees
with the exact sign of (x × u)·(x × w) where it decides. The test of the check,
`checkRejectsEdgesThatMeetInTheirInterior`, must still fail when the shortcut is wrong; the folds it gives have
(x × u)·(x × w) > 0.

## 3. Part 2: the crossing in double-double, with certified rounding

### 3.1 The formulation

The crossing point is X = s (a × b) × (c × d) with s = σ(cda), the vector that `crossingVector` computes: by
(a × b) × (c × d) = [abd] c − [abc] d it is the same exact vector. The proposal evaluates it as n × m with n = a × b
and m = c × d, in double-double, with an absolute error bound for every value.

The form matters. For edges of length L at an angle φ, |n| ≈ L₁, |m| ≈ L₂ and |X| ≈ L₁L₂ sin φ.
- The components of n and m are differences of products of size 1. In double-double each has an absolute error of a
  few u², so a relative error of about u²/L. The error of X relative to |X| is then about u²(1/L₁ + 1/L₂)/sin φ
  times a small constant: about 10⁻²⁴ for edges of 1 m crossing at 45°, against the u = 1.1·10⁻¹⁶ of a double.
- The determinants of [abd] c − [abc] d are about L₁L₂ sin φ, and a double-double evaluation of a determinant has
  an error of a few u² times its permanent, which is about 1. By the same estimate, not measured, the bound for
  edges of 1 m would be about a fifth of an ulp of the quotients, so that about half of their crossings would be
  left undecided, and below 10 cm nearly all.

### 3.2 The arithmetic

A value is a pair (h, l) of doubles and a bound E with |V − (h + l)| ≤ E for the exact value V. Write u = 2⁻⁵³ and
η = 2⁻¹⁰⁰⁰. Rounding to nearest gives |fl(x) − x| ≤ u|fl(x)| in the normal range, and at most 2⁻¹⁰⁷⁵ below it.

**Components.** For a vector with exact errors (`hasErrors()`), each component is exactly the rounded product plus
its error: (getX(), getXError()), (getY(), getYError()) and (getZ(), 0), with E = 0. Vectors without exact errors
(products below 2⁻⁹⁶⁸) go to the exact path.

**Product.** For (h₁, l₁; E₁) and (h₂, l₂; E₂), compute p = fl(h₁h₂), e = fma(h₁, h₂, −p), t₁ = fl(l₁h₂),
t₂ = fma(h₁, l₂, t₁) and l = fl(t₂ + e). The result is (p, l) with

  E = (|h₁| + |l₁|)E₂ + (|h₂| + |l₂|)E₁ + E₁E₂ + |l₁l₂| + u(|t₁| + |t₂| + |l|) + η.

*Proof.* With A = h₁ + l₁ + α and B = h₂ + l₂ + β, AB − (h₁ + l₁)(h₂ + l₂) = (h₁ + l₁)β + (h₂ + l₂)α + αβ, which
gives the first three terms. Further (h₁ + l₁)(h₂ + l₂) = p + e + h₁l₂ + l₁h₂ + l₁l₂, where p + e = h₁h₂ exactly if
|p| ≥ 2⁻⁹⁶⁸, and e is off by at most 2⁻¹⁰⁷⁵ otherwise. With t₁ = l₁h₂ + δ₁, t₂ = h₁l₂ + t₁ + δ₂ and l = t₂ + e + δ₃,
p + l differs from it by l₁l₂ − δ₁ − δ₂ − δ₃. The four absolute errors below the normal range are at most
4·2⁻¹⁰⁷⁵ < η. ∎

**Difference.** For (h₁, l₁; E₁) and (h₂, l₂; E₂), compute (s, t) = TwoSum(h₁, −h₂), g = fl(l₁ − l₂), l = fl(t + g)
and (h, l′) = TwoSum(s, l). The result is (h, l′) with E = E₁ + E₂ + u(|g| + |l|).

*Proof.* TwoSum is exact, so s + t = h₁ − h₂ and h + l′ = s + l. The two roundings add u|g| and u|l|. A sum whose
result is subnormal is exact. ∎ After the renormalisation |l′| ≤ u|h|.

**The bounds** are sums of products of non-negative computed numbers, each step with at most about ten roundings
low by a relative u. A factor 1 + 2⁻⁴⁰ = 1 + 2¹³u per step covers them, with η added where a step multiplies.

**The vectors.** A cross product takes six products and three differences, (a × b)ₓ = a_y b_z − a_z b_y and
cyclically. So n, m and n × m take 18 products and 9 differences.

### 3.3 The certification

`EllipsoidConstructions.round` divides the components by the absolute value of the largest one, the first of equal
ones, and rounds each quotient to nearest, ties to even. The double-double stage gives the same doubles, or none:
- **The largest component** k is accepted if |h_k| − |l_k| − E_k > |h_j| + |l_j| + E_j for both j ≠ k, with a
  relative margin of 2⁻⁵⁰ for the roundings of these two sums. Then |X_k| > |X_j| strictly, and `round` chooses k
  as well. Its result is ±1, with the sign of h_k (certain, as |h_k| > |l_k| + E_k) times s.
- **The other quotients.** Let K = |X_k|, given by the pair (|h_k|, ±l_k) and E_k. Compute a candidate double q
  for X_i/K by any means: its accuracy needs no proof. The prototype uses q₁ = h_i/K_h and one correction with the
  remainder fma(−q₁, K_h, h_i) + (l_i − q₁K_l).

**Lemma.** Let h⁺ = (succ(q) − q)/2 and h⁻ = (q − pred(q))/2. If X_i − (q + h⁺)K < 0 < X_i − (q − h⁻)K, then
RN(X_i/K) = q.

*Proof.* As K > 0, q − h⁻ < X_i/K < q + h⁺: the quotient lies strictly between the midpoints of q and its
neighbours, so q is the nearest double and there is no tie. ∎

Both signs are decided from the pairs with bounds:
- Y = X_i − qK, with q exact: (p, e) = TwoProd(q, K_h), (y_s, y_t) = TwoSum(h_i, −p), and
  y_l = fl(fl(fl(y_t + l_i) − e) − fl(q K_l)). Its bound is E_i + |q|E_k plus u times the four rounded values, plus
  η.
- Y − h⁺K and Y + h⁻K: h⁺ and h⁻ are powers of two, so h⁺K_h and h⁻K_h are exact, and h⁺K_l and h⁻K_l are exact
  unless they underflow, which η covers. Each bound adds h⁺E_k or h⁻E_k and u times the three rounded values.
- **Guards:** |K_h| ≥ 2⁻⁴⁰⁰ and |q| ≥ 2⁻⁵⁰⁰, so that p ≥ 2⁻⁹⁰⁰ and e is exact. A component that is zero, or below
  2⁻⁵⁰⁰ of the largest, is not certified.

### 3.4 The fallback, and why nothing changes

If any step does not certify, `crossing` computes `round(crossingVector(...))` as now. When it does, the result is
the correctly rounded quotient of the same exact vector, divided by the same component, so it is the same three
doubles that `round` returns. Hence:
- the result is still a function of the crossing point alone, which the snap rounding of arcs needs
  ([`geographic-snap-rounding.md`](geographic-snap-rounding.md) §14.1);
- the error e_X of [`geographic-kernel.md`](geographic-kernel.md) §4 is unchanged;
- every result of the buffer, the overlay and the snap rounding is the same to the bit.

`crossingVector`, which the snap rounding of arcs uses as an exact vector, is not changed. The preconditions that
`crossing` checks, `edgeIntersection` = CROSSING and the sign s = orientation(c, d, a), stay as they are; both are
decided by their filters for nearly every crossing.

### 3.5 Measured

The prototype (Appendix) was compared with the exact construction on 360,000 random crossings: none of the doubles it
certified differed. In the general families, edges of length L in degrees around random centres cross at angles from
0.05 to π − 0.05 rad or, for half of them, from 10⁻¹³ to 10⁻¹ rad. In one run of 60,000 crossings:

| Edge length | Certified |
|---|---|
| over 0.001° (110 m) | 100 % |
| 0.0001–0.001° (11–110 m) | 99.94 % |
| 10⁻⁵–10⁻⁴° (1.1–11 m) | 97.7 % |
| 10⁻⁶–10⁻⁵° (0.11–1.1 m) | 87.7 % |
| 10⁻⁷–10⁻⁶° (1–11 cm) | 82.6 % |
| 10⁻¹³–10⁻¹²° | 33 % |

The failures are at small crossing angles: the error relative to |X| grows like 1/(L sin φ). Crossings on or close to
the equator or the meridians 0°, ±90° and 180°, where a component is 0 or tiny, are certified in 22–49 % of the
cases, and an exact zero never.

In the buffers of [`geographic-buffer.md`](geographic-buffer.md) §6 every crossing went through the prototype and was
compared with the exact one:

| Input | Crossings | Certified | Different |
|---|---|---|---|
| 1k-vertex smooth line, d 100 m | 91 | 91 | 0 |
| 1k-vertex noisy line, d 1 km | 811 | 810 | 0 |
| the same, no simplification | 4,101 | 4,100 | 0 |
| 10k-vertex noisy line, d 1 km | 8,581 | 8,573 | 0 |
| the same, no simplification | 41,595 | 41,585 | 0 |
| 2k-vertex noisy ring, d 1 km | 3,934 | 3,934 | 0 |
| 2k-vertex noisy ring, d −500 m | 3,669 | 3,667 | 0 |

A crossing took about 0.2 µs, against 2.4 µs for the exact construction (20,000 general crossings, steady state).

## 4. Both parts together

Best of 8 s at steady state, on the same machine, 23 December 2026; the planar buffer for comparison:

| Input | Now | Part 1 | Parts 1 and 2 | Planar |
|---|---|---|---|---|
| 1k-vertex smooth line, d 100 m | 0.68 ms | 0.69 ms | 0.54 ms | 0.13 ms |
| 1k-vertex noisy line, d 1 km | 13.3 ms | 12.6 ms | 11.3 ms | 7.1 ms |
| the same, no simplification | 61.8 ms | 58.1 ms | 50.0 ms | 28.4 ms |
| 2k-vertex noisy ring, d 1 km | 60.8 ms | 57.6 ms | 50.7 ms | 29.5 ms |

The noisy buffers would take 1.6–1.8× the planar buffer instead of 1.9–2.2×, and the smooth line 4.2× instead of 5.2×.
The benchmarks of the overlay and relate ([`geographic-overlay.md`](geographic-overlay.md) §9) did not change beyond
their noise at 10,000 and 100,000 vertices: relate constructs no crossings, and the overlay rounds arcs, which meet
only at their ends. The intersections at 1,000 vertices were about a tenth faster, which may be noise.

## 5. Complexity and risk

| | Part 1 | Part 2 |
|---|---|---|
| Code | about 15 lines in `SnapFilter`, 1 in `check` | a class of about 120 lines, 3 lines in `crossing` |
| Proof | the lemma of §2; the bound is that of `geographic-kernel.md` §3.5 | the rules of §3.2 and the lemma of §3.3, about a page |
| Tests | the filter against the exact sign | §6, about 200 lines |
| Gain, noisy buffers | 5–6 % | 10–14 % more |
| Gain, smooth line | none | 21 % |
| If it were wrong | the check would miss a fold that the snap rounding cannot produce | a crossing would be rounded wrongly, without any sign |

Part 1 has the better ratio of gain to code. Part 2 brings more, but its failure mode is silent: a bound that is too
small would return a double one ulp from the correct one, rarely, and two constructions of the same crossing point
from different edges could then give different doubles. The verification mode of §6 is the main defence against that, besides the proof.

## 6. Tests, if implemented

- **The rules** of §3.2, each against `BigDecimal`, on inputs that make the errors large: low parts of ±u|h|,
  cancellation in the differences, values near 2⁻⁹⁶⁸ and in the subnormal range. The true error must lie within the
  bound.
- **Agreement:** the random families of §3.5, including the equator, the axis meridians, edges on a meridian or the
  equator, and crossings at 45° longitude where two components are equal. The doubles must be identical wherever the
  stage certifies, and the certified fractions above thresholds, so that a bound that becomes too loose is noticed.
- **A verification mode:** a system property, set for the test run, under which every certified crossing is also
  constructed exactly and a difference throws. The whole suite then checks the stage, at no cost outside the tests.
- **Mutations:** bounds a tenth and a thousandth of their value, terms left out, the wrong half-gap at powers of two,
  the strict comparisons made weak, the sign s left out.
- **Results:** the comparison of the committed and the new code on random buffers, overlays and relates, as for the
  static filters (`geographic-buffer.md` §6): the same to the bit.

## 7. Considered and not proposed

- **A double-double orientation** for the check: Part 1 settles those pairs without new arithmetic. The exact
  orientations that remain elsewhere are rare.
- **Triple-double** for very short or nearly parallel crossings: the exact path already handles them, and they are
  rare in the buffers.
- **Dropping or sampling the check:** about 8 % of the noisy buffer after Part 1, estimated from the profile, but it
  removes the guard against mistakes in the proofs or the code.
- **Interval arithmetic in doubles** cannot certify a correct rounding: an enclosure of an inexact quotient spans
  two adjacent doubles, and with them the midpoint that decides.

## Appendix: the prototype

The double-double part, as measured, without the counters. `w` holds triples (h, l, E); a vector is three triples.

```java
static final double U = 0x1p-53, ETA = 0x1p-1000, SLACK = 1 + 0x1p-40, MIN = 0x1p-400;

// the components of v, exact
static boolean load(NVector v, double[] w, int o) {
    if (!v.hasErrors()) return false;
    w[o] = v.getX(); w[o + 1] = v.getXError(); w[o + 2] = 0;
    w[o + 3] = v.getY(); w[o + 4] = v.getYError(); w[o + 5] = 0;
    w[o + 6] = v.getZ(); w[o + 7] = 0; w[o + 8] = 0;
    return true;
}

// the product of the triples at i and j, at o
static void mul(double[] w, int i, int j, int o) {
    double h1 = w[i], l1 = w[i + 1], e1 = w[i + 2], h2 = w[j], l2 = w[j + 1], e2 = w[j + 2];
    double p = h1 * h2, e = Math.fma(h1, h2, -p);
    double t1 = l1 * h2, t2 = Math.fma(h1, l2, t1), l = t2 + e;
    double err = (Math.abs(h1) + Math.abs(l1)) * e2 + (Math.abs(h2) + Math.abs(l2)) * e1 + e1 * e2
            + Math.abs(l1 * l2) + U * (Math.abs(t1) + Math.abs(t2) + Math.abs(l));
    w[o] = p; w[o + 1] = l; w[o + 2] = err * SLACK + ETA;
}

// the difference of the triples at i and j, renormalised, at o
static void sub(double[] w, int i, int j, int o) {
    double a = w[i], b = -w[j];
    double s = a + b, bb = s - a, t = (a - (s - bb)) + (b - bb);
    double g = w[i + 1] - w[j + 1], l = t + g;
    double h = s + l, bv = h - s, r = (s - (h - bv)) + (l - bv);
    double err = (w[i + 2] + w[j + 2] + U * (Math.abs(g) + Math.abs(l))) * SLACK;
    w[o] = h; w[o + 1] = r; w[o + 2] = err;
}

// the cross product of the vectors at i and j, at o; o + 9 .. o + 11 is scratch
static void cross(double[] w, int i, int j, int o) {
    int t = o + 9;
    mul(w, i + 3, j + 6, o); mul(w, i + 6, j + 3, t); sub(w, o, t, o);
    mul(w, i + 6, j, o + 3); mul(w, i, j + 6, t); sub(w, o + 3, t, o + 3);
    mul(w, i, j + 3, o + 6); mul(w, i + 3, j, t); sub(w, o + 6, t, o + 6);
}

// the crossing of a-b and c-d, which cross; null if the rounding is not certified
static NVector crossing(NVector a, NVector b, NVector c, NVector d) {
    double[] w = new double[72];
    if (!load(a, w, 0) || !load(b, w, 9) || !load(c, w, 18) || !load(d, w, 27)) return null;
    cross(w, 0, 9, 36);
    cross(w, 18, 27, 48);
    cross(w, 36, 48, 60);
    int sign = EllipsoidPredicates.orientation(c, d, a);
    int k = 0;
    for (int i = 1; i < 3; i++) if (Math.abs(w[60 + 3 * i]) > Math.abs(w[60 + 3 * k])) k = i;
    double kh = w[60 + 3 * k], kl = w[61 + 3 * k], ke = w[62 + 3 * k];
    if (Math.abs(kh) < MIN) return null;
    double low = (Math.abs(kh) - Math.abs(kl) - ke) * (1 - 0x1p-50);
    for (int i = 0; i < 3; i++) {
        if (i == k) continue;
        double high = (Math.abs(w[60 + 3 * i]) + Math.abs(w[61 + 3 * i]) + w[62 + 3 * i]) * (1 + 0x1p-50);
        if (!(low > high)) return null;
    }
    if (kh < 0) { kh = -kh; kl = -kl; }
    double[] r = new double[3];
    for (int i = 0; i < 3; i++) {
        double xh = w[60 + 3 * i], xl = w[61 + 3 * i], xe = w[62 + 3 * i];
        if (i == k) { r[i] = Math.signum(xh) * sign; continue; }
        // a candidate, by any means
        double q1 = xh / kh, rem = Math.fma(-q1, kh, xh) + (xl - q1 * kl), q = q1 + rem / kh;
        if (!(Math.abs(q) >= 0x1p-500)) return null;
        double hp = (Math.nextUp(q) - q) / 2, hm = (q - Math.nextDown(q)) / 2;
        // Y = X_i - q K, with its bound
        double p = q * kh, e = Math.fma(q, kh, -p);
        double ys = xh - p, bb = ys - xh, yt = (xh - (ys - bb)) + (-p - bb);
        double f1 = q * kl, g1 = yt + xl, g2 = g1 - e, yl = g2 - f1;
        double ey = xe + Math.abs(q) * ke + U * (Math.abs(f1) + Math.abs(g1) + Math.abs(g2) + Math.abs(yl)) + ETA;
        // X_i - (q + hp) K < 0 and X_i - (q - hm) K > 0
        double z1 = ys - hp * kh, z2 = yl - hp * kl, z = z1 + z2;
        double bz = (ey + hp * ke + U * (Math.abs(z1) + Math.abs(z2) + Math.abs(z))) * SLACK + ETA;
        double u1 = ys + hm * kh, u2 = yl + hm * kl, v = u1 + u2;
        double bv = (ey + hm * ke + U * (Math.abs(u1) + Math.abs(u2) + Math.abs(v))) * SLACK + ETA;
        if (!(z < -bz && v > bv)) return null;
        r[i] = q * sign;
    }
    return new NVector(r[0], r[1], r[2]);
}
```

`EllipsoidConstructions.crossing` called it after its check of `edgeIntersection`, and fell back to
`round(crossingVector(a, b, c, d))` on null. A production version would keep the values in local variables instead
of an array, and need the tests of §6.

The shortcut of Part 1, as measured, in `GeographicSnapRounder.check` before the orientation:

```java
// (x x u).(x x w) < 0, certified with the normals of geographic-kernel.md 3.4: then x-u and x-w meet only in x
static boolean apart(NVector x, NVector u, NVector w) {
    if (!x.hasErrors() || !u.hasErrors() || !w.hasErrors()) return false;
    double[] n = new double[3], e = new double[3], m = new double[3], f = new double[3];
    EllipsoidConstructions.normal(x, u, n, e);
    EllipsoidConstructions.normal(x, w, m, f);
    double g = n[0] * m[0] + n[1] * m[1] + n[2] * m[2];
    double err = 0, mag = 0;
    for (int i = 0; i < 3; i++) {
        err += Math.abs(n[i]) * f[i] + e[i] * (Math.abs(m[i]) + f[i]);
        mag += Math.abs(n[i] * m[i]);
    }
    err = (err + 3.001 * 0x1p-53 * mag + 0x1p-1000) * (1 + 0x1p-45);
    return g < -err;
}
```
