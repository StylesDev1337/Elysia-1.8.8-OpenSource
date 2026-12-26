param(
    [switch]$SkipBuild,
    [switch]$NoCommit,
    [switch]$DryRun,
    [string]$Token = ""
)

# Elysia GitHub Release publisher.
# - version/tag: read from build.gradle (must match ElysiaClient.VERSION)
# - release title: "v<version> dev released"
# - release body: ./update.md
# - asset: newest Elysia*.jar in build/libs
# - token: -Token, or $env:GITHUB_TOKEN, or $env:GH_TOKEN (needs repo Contents: read/write)

$ErrorActionPreference = "Stop"
try {
    [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
} catch { }

function Info([string]$msg) { Write-Host "[release] $msg" -ForegroundColor Cyan }
function Fail([string]$msg) { Write-Host "[release] ERROR: $msg" -ForegroundColor Red; exit 1 }

function Invoke-GitHubApi {
    param(
        [string]$Method,
        [string]$Uri,
        [byte[]]$Body
    )
    $params = @{
        Method  = $Method
        Uri     = $Uri
        Headers = $script:ApiHeaders
    }
    if ($null -ne $Body) {
        $params["Body"] = $Body
        $params["ContentType"] = "application/json; charset=utf-8"
    }
    Invoke-RestMethod @params
}

try {
    Set-Location -LiteralPath $PSScriptRoot

    if (-not (Test-Path -LiteralPath ".git")) { Fail "Not a git repository: $PSScriptRoot" }
    if (-not (Test-Path -LiteralPath "build.gradle")) { Fail "build.gradle not found" }

    # ---------- version ----------
    $gradleText = [IO.File]::ReadAllText((Join-Path $PSScriptRoot "build.gradle"), [Text.Encoding]::UTF8)
    $m = [regex]::Match($gradleText, "(?m)^\s*version\s*=\s*['""]([^'""]+)['""]")
    if (-not $m.Success) { Fail "Cannot read version from build.gradle" }
    $version = $m.Groups[1].Value.Trim()
    if ([string]::IsNullOrWhiteSpace($version)) { Fail "Empty version in build.gradle" }

    $clientPath = Join-Path $PSScriptRoot "src\dev\elysia\client\ElysiaClient.java"
    if (Test-Path -LiteralPath $clientPath) {
        $clientText = [IO.File]::ReadAllText($clientPath, [Text.Encoding]::UTF8)
        $cm = [regex]::Match($clientText, 'public\s+static\s+final\s+String\s+VERSION\s*=\s*"([^"]+)"')
        if ($cm.Success -and $cm.Groups[1].Value.Trim() -ne $version) {
            Fail "Version mismatch: build.gradle=$version but ElysiaClient.VERSION=$($cm.Groups[1].Value.Trim())"
        }
    }

    $tag = $version
    $title = "v$version dev released"
    $branch = (& git rev-parse --abbrev-ref HEAD).Trim()
    if ($LASTEXITCODE -ne 0 -or $branch -eq "HEAD" -or [string]::IsNullOrWhiteSpace($branch)) {
        Fail "Not on a branch (detached HEAD?)"
    }

    $remoteUrl = (& git remote get-url origin).Trim()
    if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($remoteUrl)) { Fail "git remote 'origin' not found" }
    $rm = [regex]::Match($remoteUrl, 'github\.com[:/]([^/]+)/([^/]+?)(?:\.git)?/?$')
    if (-not $rm.Success) { Fail "Cannot parse GitHub owner/repo from origin: $remoteUrl" }
    $repo = "$($rm.Groups[1].Value)/$($rm.Groups[2].Value)"
    $commitSha = (& git rev-parse HEAD).Trim()

    Info "Repository : $repo"
    Info "Branch     : $branch @ $commitSha"
    Info "Version    : $version"
    Info "Title      : $title"

    # ---------- release notes ----------
    $notesPath = Join-Path $PSScriptRoot "update.md"
    if (-not (Test-Path -LiteralPath $notesPath)) { Fail "update.md not found in repository root" }
    $notes = [IO.File]::ReadAllText($notesPath, [Text.Encoding]::UTF8).Trim()
    if ([string]::IsNullOrWhiteSpace($notes)) { Fail "update.md is empty" }

    # ---------- build & choose latest jar ----------
    if (-not $SkipBuild) {
        $gradlew = if (Test-Path -LiteralPath (Join-Path $PSScriptRoot "gradlew.bat")) { "gradlew.bat" } else { "gradlew" }
        Info "Building jar: $gradlew jar"
        & (Join-Path $PSScriptRoot $gradlew) jar --console=plain -q
        if ($LASTEXITCODE -ne 0) { Fail "Gradle build failed (exit $LASTEXITCODE)" }
    }
    $libsDir = Join-Path $PSScriptRoot "build\libs"
    if (-not (Test-Path -LiteralPath $libsDir)) { Fail "build/libs not found; run without -SkipBuild" }
    $jars = @(Get-ChildItem -LiteralPath $libsDir -Filter "Elysia*.jar" -File | Sort-Object LastWriteTime -Descending)
    if ($jars.Count -eq 0) { Fail "No Elysia*.jar in build/libs" }
    $asset = $jars[0]
    if ($asset.Name -ne "Elysia$version.jar") {
        Write-Host "[release] WARNING: newest jar is $($asset.Name), expected Elysia$version.jar" -ForegroundColor Yellow
    }
    $assetSha = (Get-FileHash -LiteralPath $asset.FullName -Algorithm SHA256).Hash.ToLower()
    Info "Asset      : $($asset.Name) ($([math]::Round($asset.Length / 1MB, 1)) MB, sha256 $assetSha)"

    if ($DryRun) {
        Info "Dry run: no git/API changes will be made."
        Info "Release body preview (update.md, $($notes.Length) chars):"
        Write-Host $notes
        exit 0
    }

    # ---------- token ----------
    # Token candidates: -Token parameter, GITHUB_TOKEN, GH_TOKEN, then the credential
    # already stored by Git Credential Manager for github.com. Try each until /user succeeds,
    # so an expired/incorrect env token does not block a working stored credential.
    $tokenCandidates = New-Object System.Collections.Generic.List[string]
    function Add-TokenCandidate([string]$candidate) {
        if (-not [string]::IsNullOrWhiteSpace($candidate) -and -not $tokenCandidates.Contains($candidate)) {
            $tokenCandidates.Add($candidate)
        }
    }
    Add-TokenCandidate $Token
    Add-TokenCandidate $env:GITHUB_TOKEN
    Add-TokenCandidate $env:GH_TOKEN
    try {
        $oldPrompt = $env:GIT_TERMINAL_PROMPT
        $oldInteractive = $env:GCM_INTERACTIVE
        $env:GIT_TERMINAL_PROMPT = "0"
        $env:GCM_INTERACTIVE = "never"
        $cred = "protocol=https`nhost=github.com`n`n" | git credential fill 2>$null
        if ($LASTEXITCODE -eq 0) {
            $credLine = $cred | Where-Object { $_ -match '^password=' } | Select-Object -First 1
            if ($credLine) { Add-TokenCandidate ($credLine -replace '^password=', '') }
            Info "Found GitHub credential in Git Credential Manager."
        }
        $env:GIT_TERMINAL_PROMPT = $oldPrompt
        $env:GCM_INTERACTIVE = $oldInteractive
    } catch {
        Info "No stored GitHub credential available."
    }
    if ($tokenCandidates.Count -eq 0) {
        Fail "GitHub token not set. Run: `$env:GITHUB_TOKEN='ghp_...' (or pass -Token), or sign in with Git Credential Manager. A classic token needs 'repo' scope; fine-grained needs Contents read/write."
    }

    # ---------- API preflight ----------
    $authedToken = $null
    $lastStatus = 0
    $lastMessage = ""
    foreach ($candidate in $tokenCandidates) {
        $script:ApiHeaders = @{
            "Authorization"         = "Bearer $candidate"
            "Accept"                = "application/vnd.github+json"
            "X-GitHub-Api-Version"  = "2022-11-28"
            "User-Agent"            = "Elysia-Release-Script"
        }
        try {
            $me = Invoke-GitHubApi -Method Get -Uri "https://api.github.com/user"
            $authedToken = $candidate
            Info "GitHub user: $($me.login)"
            break
        } catch {
            $status = 0
            try { $status = [int]$_.Exception.Response.StatusCode } catch { }
            $lastStatus = $status
            $lastMessage = $_.Exception.Message
            if ($status -eq 401 -or $status -eq 403) {
                Info "A token candidate was rejected (HTTP $status); trying next credential..."
            }
        }
    }
    if ($null -eq $authedToken) {
        Fail "GitHub API auth failed (HTTP $lastStatus): $lastMessage. Set a valid GITHUB_TOKEN / -Token, or login with Git Credential Manager."
    }
    $Token = $authedToken

    $existingRelease = $null
    try {
        $existingRelease = Invoke-GitHubApi -Method Get -Uri "https://api.github.com/repos/$repo/releases/tags/$([uri]::EscapeDataString($version))"
    } catch {
        $status = 0
        try { $status = [int]$_.Exception.Response.StatusCode } catch { }
        if ($status -ne 404) { Fail "Cannot check existing release (HTTP $status): $($_.Exception.Message)" }
    }
    if ($null -ne $existingRelease) {
        Fail "Release for tag '$tag' already exists: $($existingRelease.html_url). Bump the version first."
    }

    # ---------- commit & push branch ----------
    $statusLines = @(& git status --porcelain)
    if ($LASTEXITCODE -ne 0) { Fail "git status failed" }
    # The release scripts live in the working tree but are intentionally not tracked.
    # Ignore them here so running a release never commits / re-tracks them.
    $dirty = @($statusLines | Where-Object { $_ -notmatch '^\?\? release\.(ps1|bat)$' })
    if ($dirty.Count -gt 0) {
        if ($NoCommit) {
            Fail "Working tree is not clean and -NoCommit was specified. Commit your changes first."
        }
        Info "Committing working tree changes..."
        & git add -A -- . ":(exclude)release.ps1" ":(exclude)release.bat"
        if ($LASTEXITCODE -ne 0) { Fail "git add failed" }
        & git commit -m "Release $title"
        if ($LASTEXITCODE -ne 0) { Fail "git commit failed" }
        $commitSha = (& git rev-parse HEAD).Trim()
    } else {
        Info "Working tree is clean."
    }

    Info "Pushing $branch to origin..."
    & git push origin $branch
    if ($LASTEXITCODE -ne 0) { Fail "git push failed" }

    # ---------- tag ----------
    $localTag = (& git rev-parse -q --verify "refs/tags/$tag") 2>$null
    $localTagOk = ($LASTEXITCODE -eq 0 -and $localTag)
    if ($localTagOk) {
        $tagCommit = (& git rev-list -n 1 $tag).Trim()
        if ($tagCommit -ne $commitSha) {
            Fail "Local tag '$tag' already exists at $tagCommit, not at HEAD $commitSha. Delete it or bump the version."
        }
        Info "Local tag '$tag' already exists at HEAD; reusing it."
    } else {
        & git tag -a $tag -m $title
        if ($LASTEXITCODE -ne 0) { Fail "git tag failed" }
        $localTag = (& git rev-parse "refs/tags/$tag").Trim()
        $localTagOk = $true
    }

    $remoteTagLine = (& git ls-remote --tags origin "refs/tags/$tag") 2>$null
    if ($remoteTagLine) {
        $remoteTagSha = (($remoteTagLine -split "\s+")[0]).Trim()
        $localTagSha = (& git rev-parse "refs/tags/$tag").Trim()
        if ($remoteTagSha -ne $localTagSha) {
            Fail "Remote tag '$tag' exists but points to a different object ($remoteTagSha). Bump the version."
        }
        Info "Remote tag '$tag' already exists and matches; skipping tag push."
    } else {
        Info "Pushing tag $tag..."
        & git push origin "refs/tags/$tag"
        if ($LASTEXITCODE -ne 0) { Fail "git push tag failed" }
    }

    # ---------- create release ----------
    Info "Creating GitHub Release..."
    $payload = [ordered]@{
        tag_name               = $tag
        target_commitish       = $commitSha
        name                   = $title
        body                   = $notes
        draft                  = $false
        prerelease             = $false
        generate_release_notes = $false
    }
    $jsonBytes = [Text.Encoding]::UTF8.GetBytes(($payload | ConvertTo-Json -Depth 10))
    $release = Invoke-GitHubApi -Method Post -Uri "https://api.github.com/repos/$repo/releases" -Body $jsonBytes
    Info "Release created: $($release.html_url)"

    # ---------- upload asset ----------
    $assetName = $asset.Name
    $uploadUri = ($release.upload_url -replace "\{.*$", "") + "?name=" + [uri]::EscapeDataString($assetName)
    $curl = Get-Command curl.exe -ErrorAction SilentlyContinue
    if (-not $curl) { Fail "curl.exe not found; release created but asset upload skipped. Upload $($asset.FullName) manually." }

    Info "Uploading $assetName ... (this can take a while for ~120 MB)"
    $curlArgs = @(
        "-sS", "--ssl-no-revoke", "--retry", "3", "-X", "POST",
        "-H", "Authorization: Bearer $Token",
        "-H", "Accept: application/vnd.github+json",
        "-H", "X-GitHub-Api-Version: 2022-11-28",
        "-H", "Content-Type: application/java-archive",
        "--data-binary", "@$($asset.FullName)",
        "--max-time", "1800",
        $uploadUri
    )
    $uploadRaw = (& curl.exe @curlArgs) -join "`n"
    if ($LASTEXITCODE -ne 0) {
        Fail "Asset upload failed (curl exit $LASTEXITCODE): $uploadRaw`nRelease exists: $($release.html_url) - upload manually or bump version."
    }
    $uploaded = $null
    try { $uploaded = $uploadRaw | ConvertFrom-Json } catch { }
    if ($null -eq $uploaded -or -not $uploaded.browser_download_url) {
        Fail "Unexpected upload response: $uploadRaw`nRelease exists: $($release.html_url)"
    }

    Write-Host ""
    Write-Host "Release published successfully." -ForegroundColor Green
    Write-Host "  Page  : $($release.html_url)"
    Write-Host "  Tag   : $tag"
    Write-Host "  Title : $title"
    Write-Host "  Asset : $($uploaded.browser_download_url) ($([math]::Round($uploaded.size / 1MB, 1)) MB)"
    exit 0
} catch {
    Fail $_.Exception.Message
}
