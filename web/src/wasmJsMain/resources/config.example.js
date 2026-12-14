// Copy to config.js (next to index.html, gitignored) and fill in your Firebase
// web app's settings: Firebase console → Project settings → Your apps → Add app
// → Web. They are not secret (the database rules protect the data), but they
// are per-project, like the Android app's google-services.json.
window.putTogetherConfig = {
    firebase: {
        apiKey: "…",
        authDomain: "your-project.firebaseapp.com",
        databaseURL: "https://your-project-default-rtdb.firebaseio.com",
        projectId: "your-project",
        appId: "1:…:web:…",
    },
    // Base of the room links browser players share; defaults to the page's own address.
    // webUrl: "https://puttogether.pages.dev",
    // For local testing against the Firebase emulators instead of a real project:
    // emulatorHost: "localhost",
};
