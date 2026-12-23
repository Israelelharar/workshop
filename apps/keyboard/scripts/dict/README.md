# Word lists and next-word models

How `app/src/main/assets/dict/*` was made (Python 3 + numpy, about 15 minutes, 8 GB of memory). Run from this folder,
with `he/`, `en/` and `out/` created next to the scripts:

1. `he.gz`, `en.gz`: OPUS OpenSubtitles v2018, monolingual raw text. `stage1.py <lang> <0|1|2> <lang>/x <file.gz> <current list> <number of lines>`
   tokenises it (drops blocks of corrupted / reversed lines and repeated lines, sets aside held-out windows); `merge.py <lang>` joins the three parts.
2. `bzcat hewiki-latest-pages-articles.xml.bz2 | wiki.py`: Hebrew Wikipedia word counts. `lexhe.py`: words that are really two ("מהקורה").
3. `build.py he out 62000 170000 90000`, `build.py en out 40000 130000 70000`: the word list (`word<TAB>ln frequency * 20`, `!` = offensive,
   never suggested) and the language model (`*.lm` -> `*_next.bin`). `hand/en_old.txt` is the FrequencyWords-based list used until v3.4.0 (`git show 15ec14a:app/src/main/assets/dict/en.txt`).
4. `rare.py <lang> out 5 8`: rare but real words as a Bloom filter (`*.rare` -> `*_rare.bin`).

The model refers to words by their line number: always replace the list, the model and the rare set together.
