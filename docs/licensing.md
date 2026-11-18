# Licensing of included third-party code

geolatte-geom is licensed under the GNU Lesser General Public License, version 3 (LGPL-3). It includes a copy of
GeographicLib-Java, which is licensed under the MIT licence. This note explains why the two licences are compatible
and what that means for users of geolatte-geom.

*This note describes the maintainers' understanding of the licences; it is not legal advice.*

## What is included

| Component | Licence | Location | Distributed in the jar |
|---|---|---|---|
| GeographicLib-Java 2.1, by Charles Karney (modified) | MIT | `geom/src/main/java/org/geolatte/geom/geodesic` | yes |
| Karney's test set of geodesics (a 5,000-line sample) | CC0 | `geom/src/test/resources/geodesic` | no (test resource) |

The package documentation of `org.geolatte.geom.geodesic` lists the changes made to GeographicLib.

## Why MIT code can be part of an LGPL-3 library

The MIT licence is a permissive licence. Its only condition is that "the above copyright notice and this
permission notice shall be included in all copies or substantial portions of the Software". It does not restrict the
licence under which the combined work is distributed. The Free Software Foundation lists it (as the "Expat" licence)
as compatible with the GPL, and therefore also with the LGPL.

As a result:
- **geolatte-geom as a whole is distributed under LGPL-3.** Users' obligations under the LGPL are unchanged by the
  inclusion of GeographicLib.
- **The GeographicLib files keep their MIT licence.** Anyone may also take those files on their own and use them
  under the MIT licence, as they could with the original.
- **The MIT notice must stay with the code.** geolatte-geom keeps it in three places:
  - the copyright header of every file copied from GeographicLib;
  - the full licence text in the package documentation of `org.geolatte.geom.geodesic`;
  - the resource `geographiclib_license` in the jar.

The CC0 test data is not part of the distributed jars. CC0 places no conditions on its use in any case.

## What this means for users

- **Using geolatte-geom as a dependency:** nothing changes. The jar carries the MIT notice, so distributing it
  unmodified satisfies the MIT condition.
- **Repackaging the jar** (shaded or fat jars, native images, or other builds that merge or filter resources): keep
  the resource `geographiclib_license`, so that the distribution still contains the MIT notice.
- **Licence scanners and SBOMs:** the Maven metadata of geolatte-geom declares only LGPL-3, because GeographicLib is
  included as source and not as a dependency. Users who track the licences of included components should record
  GeographicLib-Java 2.1 (MIT) as part of geolatte-geom.
