# glass-voice

A 15-second 3D film for the singing app "קול מפותח": the voice is a glass marble. It climbs the scale, lands too low on "la", corrects itself, reaches the high "do", and the page goes dark and lights up. One shot, no cuts. The same film is also drawn as pictures for a website opening that moves with the scroll.

**Style reference:** a film by yadokari_app on TikTok (video 7722121238663023911), as a level to reach. Nothing of it is in this repository: no picture, sound, icon or text.

## Files
`timeline.py` all the times (marble, camera, focus, light, words) · `art.py` the page and the hand signs, from the app's own `hand-poses.ts` and fonts · `scene.py` Blender scene · `sound.py` the sound, from numbers · `film.py` joins into mp4 · `web.py` pictures for a website.

## How to draw
Only on GitHub: the workflow `glass-voice` (Run workflow). Blender 4.5.9 LTS is taken from its own site or an official mirror and its hash is checked.

| What | frames | percent | samples | fps | result | aspect | About |
|---|---|---|---|---|---|---|---|
| Stills to look at | `0-455/12` | 40 | 48 | 30 | film | tall | 3 minutes |
| Whole film, draft | `all` | 50 | 36 | 30 | film | tall | 20 minutes |
| Whole film, final | `all` | 100 | 64 | 60 | film | tall | 3 hours |
| Website, phone | `all` | 75 | 48 | 15 | web | tall | 30 minutes |
| Website, computer | `all` | 84 | 48 | 15 | web | wide | 30 minutes |

Frame numbers follow the fps. The length is `DUR` in `timeline.py` and once more in the workflow (15.2).

## Decisions log
| Date | Decision | Why |
|---|---|---|
| 2026-12-24 | Path tracing in Blender, not Three.js or an AI video model | Only real light bending gives this look, and every touch has to be exactly on time |
| 2026-12-24 | The notes are paperweights: the sign is printed under the glass | Clear glass with the sign on top looked like black stones, then like eggs |
| 2026-12-24 | One wrong note in the middle, in the app's own blue for "too low" | It is what the app does, and it is what people remember |
| 2026-12-24 | Orange for the big hand, although the app has two colours | The glass needs large shapes to bend |
