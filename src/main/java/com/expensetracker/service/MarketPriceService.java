package com.expensetracker.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fetches the latest market price for a ticker symbol from one of:
 *
 *   - Yahoo Finance (stocks / ETFs)         e.g. RELIANCE.NS, AAPL
 *       https://query1.finance.yahoo.com/v8/finance/chart/RELIANCE.NS
 *
 *   - MFAPI.in (Indian mutual fund NAV)     e.g. MF:120503
 *       https://api.mfapi.in/mf/120503/latest
 *
 *   - CoinGecko (crypto in INR)             e.g. CRYPTO:bitcoin
 *       https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=inr
 *
 *   - gold-api.com (spot gold / silver in USD/oz) + Frankfurter (USD->INR)
 *       e.g. GOLD or SILVER  -> converted to INR per gram
 *
 * Routing is based on the ticker prefix:
 *   MF:&lt;code&gt;       -> MFAPI
 *   CRYPTO:&lt;coinId&gt; -> CoinGecko
 *   GOLD / SILVER       -> gold-api.com + FX
 *   everything else     -> Yahoo Finance
 *
 * Yahoo recognises NSE tickers as {@code <SYMBOL>.NS}, BSE as
 * {@code <SYMBOL>.BO} and US stocks as the plain symbol (AAPL, MSFT).
 *
 * Results are cached in-process for 5 minutes (FX rate for 6 hours) so the
 * page does not hammer any API when the user reloads the investments list.
 */
public class MarketPriceService {

    private static final Duration CACHE_TTL    = Duration.ofMinutes(5);
    private static final Duration FX_TTL       = Duration.ofHours(6);
    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(6);
    private static final String   YAHOO_BASE   =
            "https://query1.finance.yahoo.com/v8/finance/chart/";
    private static final String   MFAPI_BASE   =
            "https://api.mfapi.in/mf/";
    private static final String   COINGECKO_BASE =
            "https://api.coingecko.com/api/v3/simple/price";
    private static final String   GOLD_BASE   =
            "https://api.gold-api.com/price/";
    private static final String   FX_URL      =
            "https://api.frankfurter.app/latest?from=USD&to=INR";
    /** Troy ounce -> gram conversion (1 oz = 31.1034768 g). */
    private static final BigDecimal GRAMS_PER_OZ = new BigDecimal("31.1034768");

    /** Match the price out of the JSON: ... "regularMarketPrice":1234.56 ... */
    private static final Pattern PRICE_RE =
            Pattern.compile("\"regularMarketPrice\"\\s*:\\s*([0-9.+\\-eE]+)");
    private static final Pattern CURRENCY_RE =
            Pattern.compile("\"currency\"\\s*:\\s*\"([A-Z]{3})\"");
    /** MFAPI NAV: ..."nav":"103.64210"... (string in the JSON) */
    private static final Pattern MF_NAV_RE =
            Pattern.compile("\"nav\"\\s*:\\s*\"([0-9.+\\-eE]+)\"");
    /** CoinGecko simple price: ..."inr":5977623... (integer or decimal). */
    private static final Pattern COINGECKO_INR_RE =
            Pattern.compile("\"inr\"\\s*:\\s*([0-9.+\\-eE]+)");
    /** gold-api.com: ..."price":4468.299805... (USD per troy ounce). */
    private static final Pattern GOLD_PRICE_RE =
            Pattern.compile("\"price\"\\s*:\\s*([0-9.+\\-eE]+)");
    /** Frankfurter: ..."INR":95.78... */
    private static final Pattern FX_INR_RE =
            Pattern.compile("\"INR\"\\s*:\\s*([0-9.+\\-eE]+)");

    /** Cached USD->INR rate (refreshed every {@link #FX_TTL}). */
    private volatile BigDecimal usdInrRate;
    private volatile Instant    usdInrFetchedAt = Instant.EPOCH;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(HTTP_TIMEOUT)
            .build();

    private final Map<String, CachedQuote> cache = new ConcurrentHashMap<>();

    /** Look up a price; returns empty on any failure (network, parse, 404). */
    public Optional<Quote> getQuote(String tickerSymbol) {
        if (tickerSymbol == null || tickerSymbol.isBlank()) return Optional.empty();
        String key = tickerSymbol.trim().toUpperCase();

        CachedQuote hit = cache.get(key);
        if (hit != null && Instant.now().isBefore(hit.expiresAt)) {
            return Optional.of(hit.quote);
        }

        Optional<Quote> fresh;
        if (key.startsWith("MF:")) {
            fresh = fetchMutualFund(key);
        } else if (key.startsWith("CRYPTO:")) {
            fresh = fetchCrypto(key);
        } else if (key.equals("GOLD") || key.equals("SILVER")) {
            fresh = fetchMetal(key);
        } else {
            fresh = fetchYahoo(key);
        }
        fresh.ifPresent(q -> cache.put(key, new CachedQuote(q, Instant.now().plus(CACHE_TTL))));
        return fresh;
    }

    /** Yahoo Finance v8 chart endpoint. */
    private Optional<Quote> fetchYahoo(String key) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(YAHOO_BASE + key + "?interval=1d&range=1d"))
                    .timeout(HTTP_TIMEOUT)
                    // Yahoo blocks the default Java UA; pretend to be a browser
                    .header("User-Agent",
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                            "AppleWebKit/537.36 (KHTML, like Gecko) " +
                            "Chrome/124.0 Safari/537.36")
                    .GET()
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return Optional.empty();

            Matcher pm = PRICE_RE.matcher(res.body());
            if (!pm.find()) return Optional.empty();
            BigDecimal price = new BigDecimal(pm.group(1));

            Matcher cm = CURRENCY_RE.matcher(res.body());
            String currency = cm.find() ? cm.group(1) : null;

            return Optional.of(new Quote(key, price, currency, Instant.now()));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    /**
     * MFAPI.in scheme NAV endpoint.
     * Ticker convention: {@code MF:<schemeCode>} e.g. {@code MF:120503}.
     * Returns latest NAV (one entry, lighter than the full history endpoint).
     */
    private Optional<Quote> fetchMutualFund(String key) {
        String code = key.substring(3).trim();             // strip "MF:"
        if (code.isEmpty() || !code.chars().allMatch(Character::isDigit)) {
            return Optional.empty();
        }
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(MFAPI_BASE + code + "/latest"))
                    .timeout(HTTP_TIMEOUT)
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return Optional.empty();

            Matcher nm = MF_NAV_RE.matcher(res.body());
            if (!nm.find()) return Optional.empty();
            BigDecimal nav = new BigDecimal(nm.group(1));

            return Optional.of(new Quote(key, nav, "INR", Instant.now()));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    /**
     * CoinGecko simple-price endpoint, INR direct.
     * Ticker convention: {@code CRYPTO:<coingecko-id>}, e.g.
     * {@code CRYPTO:bitcoin}, {@code CRYPTO:ethereum}, {@code CRYPTO:solana}.
     * Find ids at https://www.coingecko.com/en/coins/&lt;name&gt; (slug).
     */
    private Optional<Quote> fetchCrypto(String key) {
        String id = key.substring(7).trim().toLowerCase();   // strip "CRYPTO:"
        if (id.isEmpty()) return Optional.empty();
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(COINGECKO_BASE + "?ids=" + id + "&vs_currencies=inr"))
                    .timeout(HTTP_TIMEOUT)
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return Optional.empty();

            Matcher pm = COINGECKO_INR_RE.matcher(res.body());
            if (!pm.find()) return Optional.empty();
            BigDecimal price = new BigDecimal(pm.group(1));

            return Optional.of(new Quote(key, price, "INR", Instant.now()));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    /**
     * Spot gold / silver via gold-api.com (USD per troy ounce), converted to
     * <strong>INR per gram</strong> so the user can enter their physical
     * holding in grams.
     *
     *   currentPrice = (USD/oz) * (INR/USD) / 31.1034768
     */
    private Optional<Quote> fetchMetal(String key) {
        String symbol = key.equals("SILVER") ? "XAG" : "XAU";
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(GOLD_BASE + symbol))
                    .timeout(HTTP_TIMEOUT)
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return Optional.empty();

            Matcher pm = GOLD_PRICE_RE.matcher(res.body());
            if (!pm.find()) return Optional.empty();
            BigDecimal usdPerOz = new BigDecimal(pm.group(1));

            BigDecimal fx = getUsdToInrRate();
            if (fx == null) return Optional.empty();

            BigDecimal inrPerGram = usdPerOz
                    .multiply(fx)
                    .divide(GRAMS_PER_OZ, 4, RoundingMode.HALF_UP);

            return Optional.of(new Quote(key, inrPerGram, "INR/g", Instant.now()));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    /** Cached USD->INR rate from Frankfurter (free, no key). 6-hour TTL. */
    private synchronized BigDecimal getUsdToInrRate() {
        if (usdInrRate != null && Instant.now().isBefore(usdInrFetchedAt.plus(FX_TTL))) {
            return usdInrRate;
        }
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(FX_URL))
                    .timeout(HTTP_TIMEOUT)
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return usdInrRate;   // keep stale rate if any

            Matcher m = FX_INR_RE.matcher(res.body());
            if (!m.find()) return usdInrRate;
            usdInrRate      = new BigDecimal(m.group(1));
            usdInrFetchedAt = Instant.now();
            return usdInrRate;
        } catch (Exception ignored) {
            return usdInrRate;   // last good value, may be null
        }
    }

    // -------------------------------------------------------------- types
    public static final class Quote {
        private final String     symbol;
        private final BigDecimal price;
        private final String     currency;
        private final Instant    fetchedAt;

        public Quote(String symbol, BigDecimal price, String currency, Instant fetchedAt) {
            this.symbol    = symbol;
            this.price     = price;
            this.currency  = currency;
            this.fetchedAt = fetchedAt;
        }
        public String     getSymbol()    { return symbol; }
        public BigDecimal getPrice()     { return price; }
        public String     getCurrency()  { return currency; }
        public Instant    getFetchedAt() { return fetchedAt; }
    }

    private static final class CachedQuote {
        final Quote   quote;
        final Instant expiresAt;
        CachedQuote(Quote q, Instant e) { this.quote = q; this.expiresAt = e; }
    }
}
