# Stamp

An Android app for keeping track of the countries you have been to. Tap a country on the map and
mark it as visited, lived in, or want to go. The Passport tab counts the result against the 195 UN
countries and breaks it down by continent.

Stamp can also fill the map in for you. It reads the GPS position saved in each photo on your
phone, or imports a Google Maps Timeline JSON file exported from Android Settings, and lists every
country, town and trip it found so you can tick the ones to add. Everything runs on the phone.
Nothing is uploaded, and there is no account.

## Layout

| Path | What lives there |
|---|---|
| `app/src/main/assets/countries.geojson` | Country shapes, built from Natural Earth by `tools/build_countries.py` |
| `app/src/main/assets/countries_10m.geojson` | The same countries in finer shapes, drawn from mid zoom in |
| `data/Atlas.kt` | Parses the shapes, and finds the country a point falls in |
| `data/VisitStore.kt` | The marks, saved as JSON in the app's private storage |
| `scan/PhotoScanner.kt` | Reads EXIF positions from MediaStore and tallies them per country |
| `scan/Timeline.kt` | Streams an Android Google Maps Timeline JSON export into visits and paths |
| `ui/WorldMap.kt` | MapLibre map drawn from the bundled GeoJSON, with no tiles |
| `data/CityOutlines.kt` | A tapped city's outline from OpenStreetMap when the bundled set lacks one |
| `assets/glyphs/` | Noto Sans Medium glyphs for city names on the map (SIL Open Font License, `OFL.txt`) |
| `data/RouteNet.kt`, `data/RoutePacks.kt` | Rail and road packs: download per country, follow a leg along the real line |
| `data/Updates.kt`, `ui/UpdateUi.kt` | Asks GitHub for the latest release and installs it from inside the app |
| `ui/Onboarding.kt` | First launch: what Stamp does, the photo scan, how to mark a country |
| `ui/Layouts.kt` | Portrait, landscape and unfolded layouts for a book-style foldable |
| `app/src/main/baseline-prof.txt` | Stamp's own code in the baseline profile, compiled at install even outside Play |

## Running it

Everything goes through `scripts/`, which keeps Gradle and the emulator inside a memory cap.

```sh
scripts/create-avd.sh      # once: makes the stamp_fold AVD (Pixel 10 Pro Fold)
scripts/emulator.sh        # boot it headless; --window to see it
scripts/run.sh             # build, install, launch
scripts/shot.sh name       # screenshot into captures/name.png
scripts/build.sh :app:testDebugUnitTest
```

## Logo and Play Store

`tools/build_icon.py` draws the logo, a globe with one cell each in the visited, lived and
want-to-go colours, and writes the launcher icon layers, `docs/logo.svg` and the store images.
Store text and images sit in `fastlane/metadata/android/en-US/`. `docs/play-console.md` holds the
answers for the Play Console forms, and `docs/privacy.md` is the privacy policy.

```sh
python3 -I tools/build_icon.py   # after changing the logo
scripts/setup-upload-key.sh      # once ever: the release key in ~/.config/stamp/, then back it up
scripts/apk.sh                   # signed stamp.apk for a GitHub release
scripts/bundle.sh                # signed app-release.aab for Play, same key
```

## Country data

The shapes are the Natural Earth admin 0 countries, which are public domain. The map draws
the 1:50m ones out to zoom 3.5 and fades to the 1:10m ones from there, so coastlines and borders
stay sharp up close. Hit testing and the photo scan use the 1:50m shapes. The 1:10m file has
exactly the same features, ids and land masses, with only the outlines finer. To rebuild both
(Shapely is needed, so use a venv):

```sh
for s in 50m 10m; do for n in countries map_subunits; do
  curl -LO https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/ne_${s}_admin_0_$n.geojson
done; done
python3 -m venv .venv && .venv/bin/pip install shapely
.venv/bin/python -I tools/build_countries.py ne_50m_admin_0_countries.geojson \
    ne_50m_admin_0_map_subunits.geojson app/src/main/assets/countries.geojson
.venv/bin/python -I tools/build_countries.py --like app/src/main/assets/countries.geojson \
    ne_10m_admin_0_countries.geojson app/src/main/assets/countries_10m.geojson
```

## License

Stamp is source-available, the way Aseprite is: build it yourself and every feature is yours for
free, Pro included. Sharing or selling builds is not allowed; the Play Store build with Pro is how
the app is paid for. The terms are in [LICENSE.md](LICENSE.md). Bundled map data and fonts keep
their own licenses, listed there.
