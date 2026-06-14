# smoke-admin.ps1 - validates Phase 6 Step 6: admin role, audit log, password reset.
# Runs against a running Jetty on http://localhost:8080.

$ErrorActionPreference = 'Stop'
$base = 'http://localhost:8080'
$rand = (Get-Random -Maximum 100000).ToString()
$adminUser = "admin_$rand"
$regularUser = "user_$rand"
$adminEmail = "$adminUser@example.com"
$regularEmail = "$regularUser@example.com"
$origPass = "OldPass123!"
$newPass  = "NewPass456!"

function Assert($cond, $msg) {
    if (-not $cond) { Write-Host "FAIL: $msg" -ForegroundColor Red; exit 1 }
    Write-Host "OK:   $msg" -ForegroundColor Green
}

function New-Session() { return New-Object Microsoft.PowerShell.Commands.WebRequestSession }

function Get-Csrf($session, $url) {
    $r = Invoke-WebRequest -Uri $url -WebSession $session -UseBasicParsing
    if ($r.Content -match 'name="_csrf"\s+value="([^"]+)"') { return $matches[1] }
    return $null
}

# PS 5.1-compatible: returns object with .StatusCode and .Content even on non-2xx or
# MaximumRedirection-throws.
function Invoke-Safe($params) {
    try {
        $r = Invoke-WebRequest @params
        return [pscustomobject]@{ StatusCode = [int]$r.StatusCode; Content = $r.Content }
    } catch {
        $resp = $_.Exception.Response
        if ($resp -eq $null) { throw }
        $body = ''
        try {
            $sr = New-Object System.IO.StreamReader($resp.GetResponseStream())
            $body = $sr.ReadToEnd(); $sr.Close()
        } catch {}
        return [pscustomobject]@{ StatusCode = [int]$resp.StatusCode; Content = $body }
    }
}

# 1. Register admin user + regular user
$s1 = New-Session
$null = Invoke-WebRequest -Uri "$base/register" -WebSession $s1 -UseBasicParsing
Invoke-WebRequest -Uri "$base/register" -Method Post -WebSession $s1 -UseBasicParsing `
    -Body @{ username = $adminUser; email = $adminEmail; password = $origPass } | Out-Null
Assert ($s1.Cookies.Count -gt 0) "admin user registered + auto-logged in"

$s2 = New-Session
$null = Invoke-WebRequest -Uri "$base/register" -WebSession $s2 -UseBasicParsing
Invoke-WebRequest -Uri "$base/register" -Method Post -WebSession $s2 -UseBasicParsing `
    -Body @{ username = $regularUser; email = $regularEmail; password = $origPass } | Out-Null
Assert ($s2.Cookies.Count -gt 0) "regular user registered"

# 2. /admin denied to non-admin
$r = Invoke-Safe @{ Uri = "$base/admin"; WebSession = $s1; UseBasicParsing = $true }
Assert ($r.StatusCode -eq 403) "non-admin gets 403 on /admin"

# 3. Promote admin user in DB
$q = "UPDATE dbo.Users SET is_admin = 1 WHERE username = '$adminUser'"
sqlcmd -S "localhost\SQLEXPRESS" -U sa -P "M@k020905" -d ExpenseTrackerDB -Q $q | Out-Null
Assert ($LASTEXITCODE -eq 0) "promoted '$adminUser' to admin in DB"

# Re-login so session picks up the new flag
$s1 = New-Session
$null = Invoke-WebRequest -Uri "$base/login" -WebSession $s1 -UseBasicParsing
Invoke-WebRequest -Uri "$base/login" -Method Post -WebSession $s1 -UseBasicParsing `
    -Body @{ username = $adminUser; password = $origPass } | Out-Null

# 4. Admin sees /admin
$r = Invoke-Safe @{ Uri = "$base/admin"; WebSession = $s1; UseBasicParsing = $true }
Assert ($r.StatusCode -eq 200) "/admin returns 200 for admin user"
Assert ($r.Content -match [Regex]::Escape($adminUser))   "admin sees self in user table"
Assert ($r.Content -match [Regex]::Escape($regularUser)) "admin sees regular user in user table"
Assert ($r.Content -match 'Recent audit log') "audit log section rendered"
Assert ($r.Content -match 'LOGIN_OK') "LOGIN_OK event present in audit log"
Assert ($r.Content -match 'REGISTER') "REGISTER event present in audit log"

# 5. Promote regular user via UI
$regularId = $null
if ($r.Content -match "<tr>\s*<td>(\d+)</td>\s*<td>$regularUser</td>") { $regularId = $matches[1] }
Assert ($regularId -ne $null) "found regular user id = $regularId"

$csrf = Get-Csrf $s1 "$base/admin"
Invoke-WebRequest -Uri "$base/admin/toggle" -Method Post -WebSession $s1 -UseBasicParsing `
    -Body @{ _csrf = $csrf; userId = $regularId; admin = '1' } | Out-Null

$r = Invoke-Safe @{ Uri = "$base/admin"; WebSession = $s1; UseBasicParsing = $true }
Assert ($r.Content -match "<tr>\s*<td>$regularId</td>\s*<td>$regularUser</td>\s*<td>[^<]+</td>\s*<td>[^<]*</td>\s*<td>yes</td>") "regular user now flagged admin=yes"
Assert ($r.Content -match 'ADMIN_TOGGLE') "ADMIN_TOGGLE event recorded"

# 6. Self-toggle blocked
$adminId = $null
if ($r.Content -match "<tr>\s*<td>(\d+)</td>\s*<td>$adminUser</td>") { $adminId = $matches[1] }
$r = Invoke-WebRequest -Uri "$base/admin/toggle" -Method Post -WebSession $s1 -UseBasicParsing `
    -Body @{ _csrf = $csrf; userId = $adminId; admin = '0' }
Assert ($r.Content -match 'cannot change your own admin flag') "self-toggle blocked with flash message"

# 7. Password reset flow
$s3 = New-Session
$null = Invoke-WebRequest -Uri "$base/forgot" -WebSession $s3 -UseBasicParsing
$r = Invoke-WebRequest -Uri "$base/forgot" -Method Post -WebSession $s3 -UseBasicParsing `
    -Body @{ email = $regularEmail }
Assert ($r.Content -match 'reset link has been generated') "neutral confirmation shown"
Assert ($r.Content -match '/reset\?token=([\w\-]+)') "dev token link displayed for known email"
$token = $matches[1]

# Unknown email: same message, no token
$s4 = New-Session
$null = Invoke-WebRequest -Uri "$base/forgot" -WebSession $s4 -UseBasicParsing
$r2 = Invoke-WebRequest -Uri "$base/forgot" -Method Post -WebSession $s4 -UseBasicParsing `
    -Body @{ email = 'nobody@nowhere.example' }
Assert ($r2.Content -match 'reset link has been generated') "same neutral confirmation for unknown email"
Assert (-not ($r2.Content -match '/reset\?token=')) "no token revealed for unknown email"

# Bad token
$r3 = Invoke-WebRequest -Uri "$base/reset?token=bogus" -WebSession $s3 -UseBasicParsing
Assert ($r3.Content -match 'invalid or has expired') "bogus token rejected"

# Good token form
$r4 = Invoke-WebRequest -Uri "$base/reset?token=$token" -WebSession $s3 -UseBasicParsing
Assert ($r4.Content -match 'Choose a new password') "valid token shows reset form"
$csrf2 = $null
if ($r4.Content -match 'name="_csrf"\s+value="([^"]+)"') { $csrf2 = $matches[1] }

# POST /reset - follow redirect; should land on /login with success flash
$r5 = Invoke-WebRequest -Uri "$base/reset" -Method Post -WebSession $s3 -UseBasicParsing `
    -Body @{ _csrf = $csrf2; token = $token; password = $newPass }
Assert ($r5.Content -match 'Password updated. Please log in.') "reset success flash shown on /login"

# Old pw fails
$s5 = New-Session
$null = Invoke-WebRequest -Uri "$base/login" -WebSession $s5 -UseBasicParsing
$r6 = Invoke-WebRequest -Uri "$base/login" -Method Post -WebSession $s5 -UseBasicParsing `
    -Body @{ username = $regularUser; password = $origPass }
Assert ($r6.Content -match 'Invalid credentials') "old password rejected"

# New pw works (login redirects to /home which lists "Welcome back")
$s6 = New-Session
$null = Invoke-WebRequest -Uri "$base/login" -WebSession $s6 -UseBasicParsing
$r7 = Invoke-WebRequest -Uri "$base/login" -Method Post -WebSession $s6 -UseBasicParsing `
    -Body @{ username = $regularUser; password = $newPass }
Assert ($r7.Content -match 'Welcome back') "new password accepted (login lands on /home)"

# Token single-use
$r8 = Invoke-WebRequest -Uri "$base/reset?token=$token" -WebSession $s3 -UseBasicParsing
Assert ($r8.Content -match 'invalid or has expired') "token is single-use"

# Audit log gained reset events
$r9 = Invoke-WebRequest -Uri "$base/admin" -WebSession $s1 -UseBasicParsing
Assert ($r9.Content -match 'PWD_RESET_REQ')  "PWD_RESET_REQ event present"
Assert ($r9.Content -match 'PWD_RESET_DONE') "PWD_RESET_DONE event present"

Write-Host "`nAll Step 6 smoke checks passed." -ForegroundColor Cyan
