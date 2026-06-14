# Phase 6 Step 5 smoke - inline SVG chart on /report
$ErrorActionPreference = 'Stop'
$base = 'http://localhost:8080'
$user = "chart_$(Get-Random -Maximum 999999)"
$pass = 'ChartPass!1'
$session = New-Object Microsoft.PowerShell.Commands.WebRequestSession

function Get-Csrf {
    param($path)
    $r = Invoke-WebRequest -Uri "$base$path" -WebSession $session -UseBasicParsing
    $m = [regex]::Match($r.Content, 'name="_csrf"\s+value="([^"]+)"')
    if (-not $m.Success) { throw "no csrf on $path" }
    return $m.Groups[1].Value
}

Write-Host "1) register + login as $user"
$csrf = Get-Csrf '/register'
Invoke-WebRequest -Uri "$base/register" -Method Post -WebSession $session -Body @{
    username=$user; email="$user@ex.com"; password=$pass; confirm=$pass; _csrf=$csrf
} -UseBasicParsing | Out-Null
$csrf = Get-Csrf '/login'
Invoke-WebRequest -Uri "$base/login" -Method Post -WebSession $session -Body @{
    username=$user; password=$pass; _csrf=$csrf
} -UseBasicParsing | Out-Null

Write-Host "2) seed expenses in 3 categories (current month)"
$today = Get-Date
$d = $today.ToString('yyyy-MM-dd')   # use today for everything to avoid future-date validation
$csrf = Get-Csrf '/expenses/new'
$rows = @(
    @{ categoryId=1; amount='40.00'; description='groceries';   expenseDate=$d }
    @{ categoryId=1; amount='25.00'; description='dinner';       expenseDate=$d }
    @{ categoryId=2; amount='15.50'; description='bus pass';     expenseDate=$d }
    @{ categoryId=3; amount='9.99';  description='movie ticket'; expenseDate=$d }
)
foreach ($r in $rows) {
    Invoke-WebRequest -Uri "$base/expenses/new" -Method Post -WebSession $session `
        -Body ($r + @{ _csrf=$csrf }) -UseBasicParsing | Out-Null
}

Write-Host "3) GET /report - assert SVG chart rendered"
$report = Invoke-WebRequest -Uri "$base/report" -WebSession $session -UseBasicParsing
if ($report.StatusCode -ne 200) { throw "report status $($report.StatusCode)" }
$html = $report.Content
if ($html -notmatch '<svg ') { throw "no <svg> on report page" }
# 3 categories used -> at least 3 <rect> bars
$bars = ([regex]::Matches($html, '<rect ')).Count
if ($bars -lt 3) { throw "expected >= 3 bars, got $bars" }
# tallest bar should be Food (65.00); tooltip <title> includes the category
if ($html -notmatch '<title>Food:') { throw "Food bar tooltip missing" }
if ($html -notmatch '<title>Transport:') { throw "Transport bar tooltip missing" }
if ($html -notmatch '<title>Entertainment:') { throw "Entertainment bar tooltip missing" }
Write-Host "   OK: SVG present, $bars bars, all three category tooltips found"

Write-Host "4) empty-month case - GET /report?month=1&year=2099"
$empty = Invoke-WebRequest -Uri "$base/report?month=1&year=2099" -WebSession $session -UseBasicParsing
if ($empty.Content -notmatch 'No spending recorded') {
    throw "expected empty-state message"
}
if ($empty.Content -match '<svg ') {
    # OK if SVG is *absent* in empty state
    throw "SVG should be hidden when no data"
}
Write-Host "   OK: empty state renders message, no SVG"

Write-Host ""
Write-Host "ALL CHART SMOKE TESTS PASSED"
