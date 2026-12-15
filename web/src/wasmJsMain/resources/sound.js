// Sound effects for the browser version, through Web Audio (WebAudioPlayer.kt calls
// window.putTogetherSound). Clips are fetched once, decoded once, and played from memory,
// so they start at once, overlap, and take any volume and pitch.
//
// Browsers keep audio silent until the person interacts with the page; the first tap,
// click or key press starts it. Sounds asked for before that are dropped rather than
// saved up for a burst. On iPhones the ringer switch mutes Web Audio, which suits sound
// effects, and "ambient" lets the player's own music keep playing alongside.
(function () {
    "use strict";

    var MAX_VOICES = 8;      // AppConfig.Sound.MAX_VOICES
    var LATE_MS = 400;       // a clip still loading this long after its moment is skipped

    var ctx = null;
    var started = false;     // a gesture has started (or is starting) the context
    var clips = new Map();   // url -> { bytes: Promise<ArrayBuffer|null>, buffer: Promise<AudioBuffer|null>|null }
    var voices = [];

    try { if (navigator.audioSession) navigator.audioSession.type = "ambient"; } catch (e) {}

    function context() {
        if (!ctx) {
            var AC = window.AudioContext || window.webkitAudioContext;
            if (!AC) return null;
            try { ctx = new AC({ latencyHint: "interactive" }); } catch (e) { ctx = new AC(); }
            watchState(ctx);
        }
        return ctx;
    }

    var gestures = ["pointerdown", "pointerup", "touchend", "keydown", "click"];

    function onGesture() {
        var c = context();
        if (!c) return;
        if (!started) {
            started = true;
            // iOS starts audio only once something actually plays inside the gesture.
            try {
                var s = c.createBufferSource();
                s.buffer = c.createBuffer(1, 1, 22050);
                s.connect(c.destination);
                s.start(0);
            } catch (e) {}
            clips.forEach(function (_, url) { decoded(url); });
        }
        if (c.state !== "running") c.resume().catch(function () {});
        if (c.state === "running") stopListening();
    }

    function watchState(c) {
        c.onstatechange = function () { if (c.state === "running") stopListening(); };
    }

    function stopListening() {
        gestures.forEach(function (g) { window.removeEventListener(g, onGesture, true); });
    }

    gestures.forEach(function (g) { window.addEventListener(g, onGesture, { capture: true, passive: true }); });

    // The context can be suspended again (e.g. iOS after a phone call): the next gesture resumes it.
    document.addEventListener("visibilitychange", function () {
        if (!document.hidden && ctx && ctx.state !== "running") {
            gestures.forEach(function (g) { window.addEventListener(g, onGesture, { capture: true, passive: true }); });
        }
    });

    function entry(url) {
        var e = clips.get(url);
        if (!e) {
            e = {
                bytes: fetch(url)
                    .then(function (r) { if (!r.ok) throw new Error("HTTP " + r.status); return r.arrayBuffer(); })
                    .catch(function (err) { console.warn("Put Together: couldn't load sound", url, err); return null; }),
                buffer: null,
            };
            clips.set(url, e);
        }
        return e;
    }

    /** The decoded clip (null if it can't be had). Decoding waits for the first gesture's context. */
    function decoded(url) {
        var e = entry(url);
        if (!e.buffer) {
            var c = context();
            if (!c) return Promise.resolve(null);
            e.buffer = e.bytes.then(function (bytes) {
                if (!bytes) return null;
                // The callback form: older Safari has no promise-returning decodeAudioData.
                return new Promise(function (resolve) {
                    c.decodeAudioData(bytes, resolve, function (err) {
                        console.warn("Put Together: couldn't decode sound", url, err);
                        resolve(null);
                    });
                });
            });
        }
        return e.buffer;
    }

    function preload(urls) {
        for (var i = 0; i < urls.length; i++) {
            if (started) decoded(urls[i]); else entry(urls[i]);
        }
    }

    function play(url, volume, rate, delayMs) {
        if (!started || document.hidden) return;
        var c = context();
        if (!c) return;
        var asked = performance.now();
        decoded(url).then(function (buffer) {
            if (!buffer) return;
            var late = performance.now() - asked;
            if (late > delayMs + LATE_MS) return;
            while (voices.length >= MAX_VOICES) {
                var old = voices.shift();
                try { old.stop(); } catch (e) {}
            }
            var source = c.createBufferSource();
            source.buffer = buffer;
            source.playbackRate.value = rate;
            var gain = c.createGain();
            gain.gain.value = volume;
            source.connect(gain);
            gain.connect(c.destination);
            source.onended = function () {
                var i = voices.indexOf(source);
                if (i >= 0) voices.splice(i, 1);
                gain.disconnect();
            };
            voices.push(source);
            source.start(c.currentTime + Math.max(0, delayMs - late) / 1000);
        });
    }

    window.putTogetherSound = { play: play, preload: preload };
})();
