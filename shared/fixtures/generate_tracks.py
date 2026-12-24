"""Writes the synthetic input tracks. Same output on every run; standard library only.

    python shared/fixtures/generate_tracks.py

The expected values are written by the Android code, see README.md.
"""
import json
import math
import random
from pathlib import Path

HERE = Path(__file__).parent
START = 1_767_225_600_000  # 2026-01-01T00:00:00Z
METERS_PER_DEGREE = 111_320.0


class Track:
    def __init__(self, lat, lon, altitude, step_s=2):
        self.lat, self.lon, self.altitude = lat, lon, altitude
        self.time, self.step_s = START, step_s
        self.rows = []

    def add(self, seconds, speed, bearing=0.0, climb=0.0, lift=False, reported=None, known_altitude=True):
        """Moves for `seconds` at `speed` m/s, climbing `climb` m/s. `reported` overrides the GPS speed."""
        for _ in range(seconds // self.step_s):
            distance = speed * self.step_s
            angle = math.radians(bearing)
            self.lat += distance * math.cos(angle) / METERS_PER_DEGREE
            self.lon += distance * math.sin(angle) / (METERS_PER_DEGREE * math.cos(math.radians(self.lat)))
            self.lon = (self.lon + 180.0) % 360.0 - 180.0
            self.altitude += climb * self.step_s
            self.time += self.step_s * 1000
            self.rows.append((
                self.time, f"{self.lat:.7f}", f"{self.lon:.7f}",
                f"{self.altitude:.2f}" if known_altitude else "NaN",
                f"{speed if reported is None else reported:.2f}", "5.0", f"{bearing % 360:.1f}", int(lift),
            ))
        return self

    def write(self, name, sport, zones=()):
        folder = HERE / name
        folder.mkdir(exist_ok=True)
        lines = ["timestampMillis,latitude,longitude,altitude,speedMps,accuracyMeters,bearing,isLift"]
        lines += [",".join(map(str, row)) for row in self.rows]
        (folder / "track.csv").write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
        (folder / "input.json").write_text(
            json.dumps({"sport": sport, "privacyZones": list(zones)}, indent=2) + "\n", encoding="utf-8", newline="\n")


def run_with_stop(step_s):
    track = Track(47.2266, 8.8184, 410.0, step_s)
    return track.add(420, 3.0, 40).add(30, 0.0, 40).add(420, 3.2, 130)


run_with_stop(2).write("run_flat_with_stop", "RUN")
run_with_stop(1).write("run_flat_with_stop_1s", "RUN")

hike = Track(46.8000, 9.8000, 1200.0)
noise = random.Random(7)
for climb in [0.15] * 20 + [-0.2] * 15 + [0.1] * 10:
    hike.add(60, 1.2, noise.uniform(0, 90), climb)
hike.write("hike_hilly", "HIKE")

Track(47.3769, 8.5417, 408.0).add(600, 7.0, 90).add(2, 60.0, 90).add(600, 8.0, 90, 0.05).write("ride_with_gps_spike", "RIDE")

(Track(46.5900, 7.9400, 2200.0)
 .add(120, 11.0, 180, -2.0)
 .add(180, 4.0, 10, 1.3, lift=True)
 .add(120, 12.0, 185, -2.2)
 .write("ski_two_runs_one_lift", "SKI"))

(Track(47.0502, 8.3093, 435.0)
 .add(60, 2.8, 0, known_altitude=False)
 .add(120, 2.8, 0, 0.1)
 .add(30, 2.8, 0, known_altitude=False)
 .add(120, 2.8, 0, -0.1)
 .write("run_unknown_altitudes", "RUN"))

(Track(48.8566, 2.3522, 35.0)
 .add(400, 3.0, 0).add(400, 3.0, 180)
 .write("run_from_privacy_zone", "RUN", [{"latitude": 48.8566, "longitude": 2.3522, "radiusMeters": 300.0}]))

Track(-17.7000, 179.9900, 5.0).add(600, 6.0, 90).write("ride_across_180", "RIDE")
