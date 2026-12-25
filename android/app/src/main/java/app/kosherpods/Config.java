package app.kosherpods;

/** Where the shared allowed list lives. */
final class Config {
    /** Public JSON file kept up to date by the GitHub job. */
    static final String ALLOWLIST_URL = "https://raw.githubusercontent.com/TryingToCode72/ta-shma/main/allowlist.json";
    /** Newest episode titles of all those shows, for search. */
    static final String TITLES_URL = "https://raw.githubusercontent.com/TryingToCode72/ta-shma/titles/titles.gz";
    /** Releases of the app itself. */
    static final String RELEASES_URL = "https://github.com/TryingToCode72/ta-shma/releases";
    /** How often the app re-downloads the list on its own. */
    static final long SYNC_EVERY_MS = 6L * 60 * 60 * 1000;
}
