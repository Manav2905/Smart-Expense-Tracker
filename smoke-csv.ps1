# Phase 6 Step 4 smoke test - CSV export/import.
# ASCII only on purpose (PS 5.1 doesn't like em-dashes in scripts).

$ErrorActionPreference = 'Stop'
$base    = 'http://localhost:8080'
$user    = "csv_$(Get-Random -Maximum 999999)"
$pass    = 'CsvPass!1'
$session = New-Object Microsoft.PowerShell.Commands.WebRequestSession

function Get-Csrf {
    param($path)
    $r = Invoke-WebRequest -Uri "$base$path" -WebSession $session -UseBasicParsing
    $m = [regex]::Match($r.Content, 'name="_csrf"\s+value="([^"]+)"')
    if (-not $m.Success) { throw "no csrf on $path" }
    return $m.Groups[1].Value
}

Write-Host "1) register and log in as $user"
$csrf = Get-Csrf '/register'
Invoke-WebRequest -Uri "$base/register" -Method Post -WebSession $session -Body @{
    username = $user; email = "$user@example.com"; password = $pass; confirm = $pass; _csrf = $csrf
} -UseBasicParsing | Out-Null
$csrf = Get-Csrf '/login'
Invoke-WebRequest -Uri "$base/login" -Method Post -WebSession $session -Body @{
    username = $user; password = $pass; _csrf = $csrf
} -UseBasicParsing | Out-Null

Write-Host "2) seed 3 expenses (one with comma in description)"
$csrf = Get-Csrf '/expenses/new'
foreach ($e in @(
    @{ amount='10.00'; categoryId=1; description='lunch'; expenseDate='2026-05-28' }
    @{ amount='25.50'; categoryId=2; description='taxi, downtown'; expenseDate='2026-05-29' }
    @{ amount='7.25';  categoryId=1; description='coffee'; expenseDate='2026-05-30' }
)) {
    $body = $e + @{ _csrf = $csrf }
    Invoke-WebRequest -Uri "$base/expenses/new" -Method Post -WebSession $session -Body $body -UseBasicParsing | Out-Null
}

Write-Host "3) GET /expenses/export.csv"
$exp = Invoke-WebRequest -Uri "$base/expenses/export.csv" -WebSession $session -UseBasicParsing
if ($exp.StatusCode -ne 200) { throw "export status $($exp.StatusCode)" }
$ct = $exp.Headers['Content-Type']
if ($ct -notlike 'text/csv*') { throw "export content-type wrong: $ct" }
$cd = $exp.Headers['Content-Disposition']
if ($cd -notlike '*attachment*') { throw "export missing attachment header: $cd" }
$csv = $exp.Content
Write-Host "   --- export body ---"
Write-Host $csv
$lines = $csv -split "`r`n" | Where-Object { $_ -ne '' }
if ($lines.Count -ne 4) { throw "expected header+3 rows, got $($lines.Count)" }
if ($lines[0] -ne 'date,category,amount,description') { throw "bad header" }
if ($csv -notmatch '"taxi, downtown"') { throw "comma field not quoted" }
Write-Host "   OK: 3 rows, comma-quoted properly"

Write-Host "4) build import CSV: 4 valid + 1 bad amount"
$tmp = Join-Path $env:TEMP "csv_import_$([guid]::NewGuid()).csv"
@"
date,category,amount,description
2026-05-20,Food,12.00,brunch
2026-05-21,Transport,9.50,bus
2026-05-22,Food,xxx,bad-amount-here
2026-05-23,Food,3.00,"quoted, with, commas"
2026-05-24,Shopping,42.00,
"@ | Out-File -FilePath $tmp -Encoding ascii -NoNewline

Write-Host "5) POST /expenses/import (multipart)"
# pull csrf from the expenses page (request attribute, in our form action)
$page = Invoke-WebRequest -Uri "$base/expenses" -WebSession $session -UseBasicParsing
$m = [regex]::Match($page.Content, 'expenses/import\?_csrf=([^"]+)"')
if (-not $m.Success) { throw "no _csrf in import action" }
$importToken = $m.Groups[1].Value

# Hand-craft a multipart/form-data POST so this works on PowerShell 5.1
# (the -Form parameter is PS 6.1+ only). Carry the session JSESSIONID cookie
# manually onto the underlying System.Net.HttpWebRequest.
Add-Type -AssemblyName System.Net.Http
$handler = New-Object System.Net.Http.HttpClientHandler
$handler.UseCookies = $false        # so our manual Cookie header survives
$client  = New-Object System.Net.Http.HttpClient($handler)
$multipart = New-Object System.Net.Http.MultipartFormDataContent
$fileBytes = [System.IO.File]::ReadAllBytes($tmp)
$byteContent = New-Object System.Net.Http.ByteArrayContent(,$fileBytes)
$byteContent.Headers.ContentType =
    [System.Net.Http.Headers.MediaTypeHeaderValue]::Parse('text/csv')
$multipart.Add($byteContent, 'file', 'import.csv')

$cookieHeader = ($session.Cookies.GetCookies($base) |
    ForEach-Object { "$($_.Name)=$($_.Value)" }) -join '; '
$client.DefaultRequestHeaders.Add('Cookie', $cookieHeader)

$task = $client.PostAsync("$base/expenses/import?_csrf=$importToken", $multipart)
$task.Wait()
$resp = $task.Result
$imp = $resp.Content.ReadAsStringAsync().Result
Write-Host "   import HTTP status: $([int]$resp.StatusCode)"
Write-Host "   import final URL  : $($resp.RequestMessage.RequestUri)"
Write-Host "   --- body excerpt ---"
Write-Host ($imp.Substring(0, [Math]::Min(800, $imp.Length)))
if (-not $resp.IsSuccessStatusCode) { throw "import HTTP $($resp.StatusCode)" }
if ($imp -notmatch 'Imported 4 expense') {
    throw "flash didn't say 4 imported. excerpt: " + (($imp -split "`n" | Select-String 'Imported' | Select-Object -First 1).ToString())
}
if ($imp -notmatch '1 row\(s\) skipped') { throw "flash didn't mention skipped row" }
Write-Host "   OK: 4 imported, 1 skipped"

Write-Host "6) verify totals: original 3 + imported 4 = 7"
$list = Invoke-WebRequest -Uri "$base/expenses" -WebSession $session -UseBasicParsing
$rowCount = ([regex]::Matches($list.Content, '<tr>')).Count - 2  # header + total footer
if ($rowCount -ne 7) { throw "expected 7 rows, got $rowCount" }
Write-Host "   OK: 7 rows in table"

Write-Host "7) POST /expenses/import without _csrf -> 403"
$noCsrf = New-Object System.Net.Http.MultipartFormDataContent
$fb = New-Object System.Net.Http.ByteArrayContent(,$fileBytes)
$noCsrf.Add($fb, 'file', 'import.csv')
$badTask = $client.PostAsync("$base/expenses/import", $noCsrf)
$badTask.Wait()
if ([int]$badTask.Result.StatusCode -ne 403) {
    throw "expected 403, got $([int]$badTask.Result.StatusCode)"
}
Write-Host "   OK: CSRF enforced"
$client.Dispose()

Remove-Item $tmp -Force
Write-Host ""
Write-Host "ALL CSV SMOKE TESTS PASSED"
