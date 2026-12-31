"""Build app/src/main/assets/cities.tsv and regions.tsv from GeoNames.

GeoNames is CC BY 4.0, credited in Settings. Download the two files and pass their paths:
  curl -LO https://download.geonames.org/export/dump/cities1000.zip && unzip cities1000.zip
  curl -LO https://download.geonames.org/export/dump/admin1CodesASCII.txt
  curl -LO https://download.geonames.org/export/dump/countryInfo.txt
  curl -LO https://download.geonames.org/export/dump/alternateNamesV2.zip
  python3 -I tools/build_places.py cities1000.txt admin1CodesASCII.txt app/src/main/assets
  python3 -I tools/build_places.py --names alternateNamesV2.zip countryInfo.txt app/src/main/assets

cities.tsv, one city per line, grouped by country and biggest first:
  geonameid  name  ascii-name  country(alpha-2)  admin1-code  lat  lon  population
regions.tsv, one first-level region per line:
  country(alpha-2)  admin1-code  name
citynames.tsv, from --names, one city per line that people also call something else:
  geonameid  name  name  ...
Those are its names in English and in the languages of its own country, such as København for
Copenhagen, for search only. Nicknames and names no longer used are left out. It covers the
cities already in cities.tsv, so it can be built on its own.
"""
import os
import sys
import unicodedata
import zipfile

# Neighbourhoods and places that no longer exist are not cities you visit.
SKIP_CODES = {"PPLX", "PPLH", "PPLQ", "PPLW", "PPLCH"}


def clean(s):
    return s.replace("\t", " ").strip()


def main(cities_path, admin1_path, out_dir):
    rows = []
    with open(cities_path, encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            if len(p) < 15 or p[7] in SKIP_CODES or not p[8]:
                continue
            rows.append((
                p[8], -int(p[14] or 0), p[0], clean(p[1]), clean(p[2]), p[10],
                "%.4f" % float(p[4]), "%.4f" % float(p[5]),
            ))
    rows.sort()
    with open(os.path.join(out_dir, "cities.tsv"), "w", encoding="utf-8") as out:
        for cc, negpop, gid, name, ascii_name, admin1, lat, lon in rows:
            out.write("\t".join([gid, name, ascii_name, cc, admin1, lat, lon, str(-negpop)]) + "\n")

    regions = []
    with open(admin1_path, encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            if len(p) < 2 or "." not in p[0]:
                continue
            cc, code = p[0].split(".", 1)
            regions.append((cc, clean(p[1]), code))
    regions.sort()
    with open(os.path.join(out_dir, "regions.tsv"), "w", encoding="utf-8") as out:
        for cc, name, code in regions:
            out.write("\t".join([cc, code, name]) + "\n")
    print(f"{len(rows)} cities, {len(regions)} regions")


def fold(s):
    """Lower case without accents, near enough to the app's own search key to spot a repeat."""
    return "".join(c for c in unicodedata.normalize("NFD", s) if not unicodedata.combining(c)).lower()


def names(alternates_zip, countries_path, out_dir):
    known, order = {}, []
    with open(os.path.join(out_dir, "cities.tsv"), encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            known[p[0]] = ({fold(p[1]), fold(p[2])}, p[3])
            order.append(p[0])
    spoken = {}
    with open(countries_path, encoding="utf-8") as f:
        for line in f:
            if not line.startswith("#"):
                p = line.split("\t")
                spoken[p[0]] = {x.split("-")[0] for x in p[15].split(",") if x} | {"en"}
    found = {}
    with zipfile.ZipFile(alternates_zip) as z, z.open("alternateNamesV2.txt") as f:
        for raw in f:
            # alternateNameId  geonameid  language  name  preferred  short  colloquial  historic
            gid = raw.split(b"\t", 2)[1].decode()
            if gid not in known:
                continue
            p = raw.decode("utf-8").rstrip("\r\n").split("\t")
            same, cc = known[gid]
            name = clean(p[3])
            if p[2] not in spoken.get(cc, {"en"}) or p[6] == "1" or p[7] == "1" or not name:
                continue
            if fold(name) in same:
                continue
            same.add(fold(name))
            found.setdefault(gid, []).append(name)
    with open(os.path.join(out_dir, "citynames.tsv"), "w", encoding="utf-8") as out:
        for gid in order:
            if gid in found:
                out.write("\t".join([gid] + sorted(found[gid])) + "\n")
    print(f"{sum(map(len, found.values()))} more names for {len(found)} cities")


if __name__ == "__main__":
    if sys.argv[1] == "--names":
        names(*sys.argv[2:5])
    else:
        main(*sys.argv[1:4])
