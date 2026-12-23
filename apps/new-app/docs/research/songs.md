# Songs: where every note comes from

Data: `src/voice/songs.ts`. Test: `tests/songs.test.ts`. Checked 2026-12-23.

15 melodies, levels 1 to 12, 7 of them connected to Mozart. Melody only, no words. Every composer died more than 70 years ago. The notes were taken from the source, not from memory, and then compared with the second source. "By program" means a script read the source file on its own and compared every pitch, start and length with our data.

| Level | id | Title | Composer (died) | Source | Licence | Range (half tones) | Second check |
|---|---|---|---|---|---|---|---|
| 1 | `yonatan` | Hänschen klein | German traditional, in a manuscript of 1784 | [Unser Liederbuch, Schott, about 1900, page 18](https://archive.org/details/unserliederbuchd02merc) | Public domain | 7 | German Wikipedia. **Ending differs, see below** |
| 2 | `twinkle` | Ah! vous dirai-je, maman | French traditional, about 1761. Mozart (1791) wrote variations on it, K.265 | [Old Songs and Rounds, music by Widor (1937), 1912, page 39](https://archive.org/details/oldsongsroundsfo00wido) | Public domain | 9 | English Wikipedia, same notes |
| 3 | `moonlight` | Au clair de la lune | French traditional, about 1780 | [Same book, page 6](https://archive.org/details/oldsongsroundsfo00wido) | Public domain | 9 | ABC file of E. Forgeot, same notes |
| 4 | `jacques` | Frère Jacques | French traditional, about 1780 | [Same book, pages 18-19](https://archive.org/details/oldsongsroundsfo00wido) | Public domain | 14 | English and German Wikipedia, same notes (the German one has a dotted rhythm in the third part) |
| 5 | `joy` | Ode to Joy | Beethoven (1827) | [Mutopia 528](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=528) | Public domain / CC0 | 12 | By program. English Wikipedia: one difference, see below |
| 5 | `bells` | Das klinget so herrlich, Magic Flute | Mozart (1791) | [Peters vocal score, 1893, pages 67-68](https://archive.org/details/diezauberflteilf00moza) | Public domain | 12 | [Novello vocal score, 1874](https://archive.org/details/magicfluteoperai00moza), same notes |
| 6 | `may` | Komm, lieber Mai, K.596 | Mozart (1791) | [Old engraved edition on Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Mozart,_Sehnsucht_nach_dem_Fr%C3%BChling_(KV_596).jpg) | Public domain | 12 | By program against the Commons MIDI, and the ABC file of F. Nordberg. **An edition that differs was rejected, see below** |
| 6 | `lullaby` | Wiegenlied op. 49 no. 4 | Brahms (1897) | [OpenScore Lieder](https://github.com/OpenScore/Lieder/tree/main/scores/Brahms%2C_Johannes/5_Lieder%2C_Op.49/4_Wiegenlied) | CC0 | 12 | By program. Mutopia 1037, same notes |
| 7 | `greensleeves` | Greensleeves (minor) | English traditional, about 1580 | [Mutopia 109](https://www.mutopiaproject.org/cgibin/piece-info.cgi?id=109) | Public domain / CC0 | 15 | By program. Mutopia 1247 is another version, see below |
| 7 | `linden` | Der Lindenbaum, first verse | Schubert (1828) | [OpenScore Lieder](https://github.com/OpenScore/Lieder/tree/main/scores/Schubert%2C_Franz/Winterreise%2C_D.911/05_Der_Lindenbaum) | CC0 | 12 | By program. [Peters, about 1890, page 56](https://archive.org/details/liederkranzsamml00unse), same notes |
| 8 | `ave` | Ave verum corpus K.618, top voice, first 16 sung bars | Mozart (1791) | [Novello, in The Musical Times](https://archive.org/details/jstor-3369959) | Public domain | 10 | By program against Mutopia 1708. That file is CC BY, so it was used only to check |
| 9 | `hand` | Là ci darem la mano, first 18 bars | Mozart (1791) | [Schirmer vocal score, about 1900, page 64](https://archive.org/details/dongiovanniopera00moza) | Public domain | 12 | [Peters vocal score, 1891, page 51](https://archive.org/details/donjuanoperinzwe00moza), same notes |
| 10 | `birds` | Der Vogelfänger bin ich ja, one verse | Mozart (1791) | [Peters vocal score, 1893, pages 22-23](https://archive.org/details/diezauberflteilf00moza) | Public domain | 14 | [Novello vocal score, 1874, page 22](https://archive.org/details/magicfluteoperai00moza), same notes |
| 11 | `rose` | Heidenröslein D.257, one verse | Schubert (1828) | [OpenScore Lieder](https://github.com/OpenScore/Lieder/tree/main/scores/Schubert%2C_Franz/Op.3/3_Heidenr%C3%B6slein%2C_D.257) | CC0 | 12 | By program. Mutopia 1555, same notes |
| 12 | `voi` | Voi che sapete, first 12 sung bars | Mozart (1791) | [Schirmer, 1908](https://archive.org/details/voichesapetetell00moza) | Public domain | 12 | [Peters vocal score, about 1910, page 63](https://archive.org/details/diehochzeitdesfi00moza), same notes |

## Not completely settled
- **`yonatan`, last note of the first and last line.** The printed source stops on the third step of the scale. We stop on the home note, as in German Wikipedia, and as the song is known in Hebrew (that last part is from memory, not from a printed Hebrew source). All other notes are the same in both. If the user sings it differently, change the last `0` in phrases 2 and 4 to `4`.
- **`joy`** follows the hymn version, which everybody sings. In the symphony the first note of the last line comes one quarter early and is held over the bar line.
- **`greensleeves`** has many versions. In Mutopia 1247 some notes of the sixth step are half a tone higher, and the rhythm at the end of the second line is a little different.
- **`twinkle`** is the French tune, so the middle lines end with two notes. The English children's song has one long note there.

## Changes made on purpose
- Small ornaments (grace notes) are left out: `may`, `lullaby`, `hand`, `birds`.
- `birds`: two breaks of two bars, where only the orchestra plays, are cut. The bars still add up.
- `hand`: the second half is sung by a woman, an octave higher. Here it is in the same octave, for one singer.
- `bells`: the upper of the two men's parts.
- `jacques` starts half a bar early, as in the printed source.
- The tempo (`beat`) is our choice, comfortable for learning. Phrases are 3 to 10 seconds.

## Left out
- **Scarborough Fair.** The version known today was written down and printed only in the 20th century, and the free old prints have other tunes.
- **Komm, lieber Mai from the Litolff album (about 1900).** It has changed notes in bar 14. The second check found it, and the source was replaced.
- **Bona nox, Lacrimosa.** Not looked up.

## Adding a song
Write it with `lines('...')` in `songs.ts`: `7:.5` = 7 half tones above the home note for half a quarter, `r` = rest, `|` = bar line, `~` = held over the bar line. The test counts every bar. Use only a source that is public domain or CC0, compare with a second one, and add a row here.

**Not in the app (2026-12-23):** `ave` (Ave verum corpus) is a Catholic hymn. No church music in the app, so it was taken out of `songs.ts`. `lullaby` moved to level 8 in its place.
