<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib prefix="c" uri="http://java.sun.com/jsp/jstl/core" %>
<c:set var="pageTitle" value="${empty loan.loanId ? 'Add loan' : 'Edit loan'}" scope="request"/>
<c:set var="mainNarrow" value="true" scope="request"/>
<%@ include file="_header.jspf" %>

<h1>${empty loan.loanId ? 'Add a new loan' : 'Edit loan'}</h1>
<p class="muted">
    Enter the basics &mdash; principal, rate and tenure &mdash; and the monthly
    EMI is calculated automatically. You don't need to do the math.
</p>

<form method="post" action="${ctx}/loans/save" class="stacked">
    <input type="hidden" name="_csrf" value="${csrfToken}">
    <c:if test="${not empty loan.loanId}">
        <input type="hidden" name="loanId" value="${loan.loanId}">
    </c:if>

    <label>
        Loan type
        <select name="loanType" required>
            <c:set var="ltype" value="${loan.loanType}"/>
            <option value="">-- pick one --</option>
            <option ${ltype == 'Home Loan'      ? 'selected' : ''}>Home Loan</option>
            <option ${ltype == 'Car Loan'       ? 'selected' : ''}>Car Loan</option>
            <option ${ltype == 'Personal Loan'  ? 'selected' : ''}>Personal Loan</option>
            <option ${ltype == 'Education Loan' ? 'selected' : ''}>Education Loan</option>
            <option ${ltype == 'Gold Loan'      ? 'selected' : ''}>Gold Loan</option>
            <option ${ltype == 'Business Loan'  ? 'selected' : ''}>Business Loan</option>
            <option ${ltype == 'Credit Card'    ? 'selected' : ''}>Credit Card</option>
            <option ${ltype == 'Other'          ? 'selected' : ''}>Other</option>
        </select>
    </label>

    <label>
        Bank / lender
        <input type="text" name="bankName" required maxlength="120"
               value="<c:out value='${loan.bankName}'/>"
               placeholder="e.g. HDFC Bank">
    </label>

    <label>
        Principal amount (&#8377;)
        <small class="muted" style="display:block; font-weight:400;">
            The total amount you borrowed.
        </small>
        <input type="number" name="principalAmount" step="0.01" min="0.01" required
               value="${loan.principalAmount}" placeholder="e.g. 2500000">
    </label>

    <label>
        Annual interest rate (%)
        <small class="muted" style="display:block; font-weight:400;">
            The rate the lender charges per year. Enter <code>8.4</code> for 8.4&percnt;.
        </small>
        <input type="number" name="interestRate" step="0.001" min="0" max="100" required
               value="${loan.interestRate}" placeholder="e.g. 8.4">
    </label>

    <label>
        Tenure (months)
        <small class="muted" style="display:block; font-weight:400;">
            How many monthly EMIs the loan runs for. Use 240 for a 20-year loan.
        </small>
        <input type="number" name="tenureMonths" step="1" min="1" max="600" required
               value="${loan.tenureMonths}" placeholder="e.g. 240">
    </label>

    <label>
        Start date
        <small class="muted" style="display:block; font-weight:400;">
            Date the first EMI is/was due.
        </small>
        <input type="date" name="startDate" required
               value="${empty loan.startDate ? today : loan.startDate}">
    </label>

    <label>
        Note (optional)
        <textarea name="note" maxlength="500"
                  placeholder="Anything to remember about this loan?"><c:out value='${loan.note}'/></textarea>
    </label>

    <c:if test="${not empty loan.emiAmount}">
        <p class="muted" style="margin:0.25rem 0 0;">
            Current EMI on record: <strong>&#8377; ${loan.emiAmount}</strong>.
            Saving with different numbers will recompute it.
        </p>
    </c:if>

    <div class="action-bar" style="margin-top:1rem;">
        <button type="submit">${empty loan.loanId ? 'Add loan' : 'Save changes'}</button>
        <a class="btn ghost" href="${ctx}/loans">Cancel</a>
    </div>
</form>

<%@ include file="_footer.jspf" %>
