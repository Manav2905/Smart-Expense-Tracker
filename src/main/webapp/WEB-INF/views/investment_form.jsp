<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="pageTitle" value="${empty inv.investmentId ? 'Add investment' : 'Edit investment'}" scope="request"/>
<c:set var="mainNarrow" value="true" scope="request"/>
<%@ include file="_header.jspf" %>

<h1>${empty inv.investmentId ? 'Add a new investment' : 'Edit investment'}</h1>
<p class="muted">
    Add a ticker symbol (e.g. <code>RELIANCE.NS</code>, <code>TCS.NS</code>,
    <code>AAPL</code>) and we'll pull the live price from Yahoo Finance.
    No ticker? We'll value it at your purchase price (or a manual price you set).
</p>

<form method="post" action="${ctx}/investments/save" class="stacked">
    <input type="hidden" name="_csrf" value="${csrfToken}">
    <c:if test="${not empty inv.investmentId}">
        <input type="hidden" name="investmentId" value="${inv.investmentId}">
    </c:if>

    <label>
        Asset name
        <input type="text" name="assetName" required maxlength="120"
               value="<c:out value='${inv.assetName}'/>"
               placeholder="e.g. Reliance Industries">
    </label>

    <label>
        Investment type
        <select name="investmentType" required>
            <c:set var="it" value="${inv.investmentType}"/>
            <option value="">-- pick one --</option>
            <option ${it == 'Stock'        ? 'selected' : ''}>Stock</option>
            <option ${it == 'Mutual Fund'  ? 'selected' : ''}>Mutual Fund</option>
            <option ${it == 'ETF'          ? 'selected' : ''}>ETF</option>
            <option ${it == 'Gold'         ? 'selected' : ''}>Gold</option>
            <option ${it == 'Fixed Deposit'? 'selected' : ''}>Fixed Deposit</option>
            <option ${it == 'Bond'         ? 'selected' : ''}>Bond</option>
            <option ${it == 'Crypto'       ? 'selected' : ''}>Crypto</option>
            <option ${it == 'Other'        ? 'selected' : ''}>Other</option>
        </select>
    </label>

    <label>
        <span class="label-row">
            <span>Ticker symbol <span class="muted" style="font-weight:400;">(optional)</span></span>
            <span class="info-icon-wrap">
                <button type="button" class="info-icon" aria-label="Ticker format help"
                        aria-expanded="false" data-info-target="ticker-help"
                        title="Show supported ticker formats">i</button>
                <div id="ticker-help" class="info-pop" role="dialog" aria-label="Ticker formats">
                <button type="button" class="info-close" aria-label="Close">&times;</button>
                <h4>Which ticker to use?</h4>
                <p style="margin:0 0 0.5rem;">Pick the right prefix for the asset type so the
                   app can fetch the live price automatically.</p>
                <table>
                    <thead>
                        <tr><th>Asset</th><th>Format</th><th>Example</th></tr>
                    </thead>
                    <tbody>
                        <tr>
                            <td>NSE stock</td>
                            <td><code>SYMBOL.NS</code></td>
                            <td><code>RELIANCE.NS</code>, <code>HDFCBANK.NS</code>, <code>TCS.NS</code></td>
                        </tr>
                        <tr>
                            <td>BSE stock</td>
                            <td><code>SYMBOL.BO</code></td>
                            <td><code>TATAMOTORS.BO</code></td>
                        </tr>
                        <tr>
                            <td>US stock</td>
                            <td><code>SYMBOL</code></td>
                            <td><code>AAPL</code>, <code>MSFT</code>, <code>GOOGL</code></td>
                        </tr>
                        <tr>
                            <td>Indian ETF</td>
                            <td><code>SYMBOL.NS</code></td>
                            <td><code>NIFTYBEES.NS</code>, <code>GOLDBEES.NS</code></td>
                        </tr>
                        <tr>
                            <td>Indian mutual fund</td>
                            <td><code>MF:&lt;schemeCode&gt;</code></td>
                            <td><code>MF:120503</code> (Axis ELSS)<br>
                                Find codes at
                                <a href="https://api.mfapi.in/mf" target="_blank" rel="noopener">api.mfapi.in/mf</a>
                            </td>
                        </tr>
                        <tr>
                            <td>Crypto</td>
                            <td><code>CRYPTO:&lt;coinId&gt;</code></td>
                            <td><code>CRYPTO:bitcoin</code>, <code>CRYPTO:ethereum</code>,
                                <code>CRYPTO:solana</code><br>
                                IDs from
                                <a href="https://www.coingecko.com" target="_blank" rel="noopener">coingecko.com</a>
                            </td>
                        </tr>
                        <tr>
                            <td>Physical gold / silver</td>
                            <td><code>GOLD</code> or <code>SILVER</code></td>
                            <td>Quantity in <strong>grams</strong>, price in INR/g</td>
                        </tr>
                        <tr>
                            <td>FD / Bond / Cash</td>
                            <td><em>leave blank</em></td>
                            <td>Uses your manual price</td>
                        </tr>
                    </tbody>
                </table>
                <p style="margin:0; font-size:0.8rem; color:var(--text-muted);">
                    Tip: search any company on
                    <a href="https://finance.yahoo.com" target="_blank" rel="noopener">finance.yahoo.com</a>
                    to find its exact ticker.
                </p>
            </div>
            </span>
        </span>
        <input type="text" name="tickerSymbol" maxlength="40"
               value="<c:out value='${inv.tickerSymbol}'/>"
               placeholder="e.g. RELIANCE.NS  /  MF:120503  /  CRYPTO:bitcoin  /  GOLD">
    </label>

    <label>
        Quantity / units
        <input type="number" name="quantity" step="0.000001" min="0.000001" required
               value="${inv.quantity}" placeholder="e.g. 10">
    </label>

    <label>
        Purchase price per unit (&#8377;)
        <input type="number" name="purchasePrice" step="0.0001" min="0.0001" required
               value="${inv.purchasePrice}" placeholder="e.g. 2400.50">
    </label>

    <label>
        Purchase date
        <input type="date" name="purchaseDate" required
               value="${empty inv.purchaseDate ? today : inv.purchaseDate}">
    </label>

    <label>
        Manual current price (&#8377;) <span class="muted" style="font-weight:400;">(optional)</span>
        <small class="muted" style="display:block; font-weight:400;">
            Only used when there's no ticker. Update it occasionally to keep
            P/L numbers honest.
        </small>
        <input type="number" name="manualPrice" step="0.0001" min="0"
               value="${inv.manualPrice}"
               placeholder="leave blank to use purchase price">
    </label>

    <label>
        Note (optional)
        <textarea name="note" maxlength="500"
                  placeholder="Anything to remember about this holding?"><c:out value='${inv.note}'/></textarea>
    </label>

    <div class="action-bar" style="margin-top:1rem;">
        <button type="submit">${empty inv.investmentId ? 'Add investment' : 'Save changes'}</button>
        <a class="btn ghost" href="${ctx}/investments">Cancel</a>
    </div>
</form>

<%@ include file="_footer.jspf" %>
