# Training the forecast

Needs Node, and Python with `numpy` and `torch`. It takes about two minutes on a normal computer.

    node rows.js made-up made0.bin 24 0 4500
    node rows.js made-up made1.bin 24 4500 9000
    node rows.js <folder with recorded cooks> real.bin 80
    python fit.py real.bin ../../android/app/src/main/resources/forecast.txt made0.bin made1.bin
    node cases.js

`fit.py` prints how far off it is on recorded cooks it hasn't seen. `cases.js` updates the examples that the app's `ForecastTest` checks, so that the app and the web page keep giving the same answers.

A folder with recorded cooks has one CSV per cook with `minutes,core_c`, and an `index.csv` with `name,kind,typical_target_c`. The kind is `slow`, `roast` or `fast`. The 187 used so far came from cooks that people shared publicly, from published charts and from two papers. They are not in this repo, so the third and fourth line need recordings of your own.
