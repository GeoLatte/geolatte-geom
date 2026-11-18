/**
 * Implementation of the org.geolatte.geom.geodesic.Pair class
 *
 * Copyright (c) Charles Karney (2013-2020) <charles@karney.com>∑ and licensed
 * under the MIT/X11 License.  For more information, see
 * https://geographiclib.sourceforge.io/
 **********************************************************************/
package org.geolatte.geom.geodesic;

/**
 * A pair of double precision numbers.
 * <p>
 * This duplicates the C++ class {@code std::pair<double, double>}.
 **********************************************************************/
public class Pair {
  /**
   * The first member of the pair.
   **********************************************************************/
  public double first;
  /**
   * The second member of the pair.
   **********************************************************************/
  public double second;
  /**
   * Constructor
   * <p>
   * @param first the first member of the pair.
   * @param second the second member of the pair.
   **********************************************************************/
  public Pair(double first, double second)
  { this.first = first; this.second = second; }
  /**
   * No-argument Constructor
   **********************************************************************/
  public Pair() {}
}
