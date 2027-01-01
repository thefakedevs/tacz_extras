param(
    [Parameter(Mandatory=$true)] [string] $Template,
    [string] $FromDemo,
    [switch] $WithRevive,
    [string] $Mods = (Join-Path $env:APPDATA 'PrismLauncher\instances\1.21.1\minecraft\mods')
)
# Run from a previously prepared local NeoForge test runtime. Never copy worlds, identities or server config.
$ErrorActionPreference = 'Stop'
$root = (Get-Item "$PSScriptRoot\..").FullName
$work = Join-Path $root ('build\prone-dedicated-' + [guid]::NewGuid().ToString('N').Substring(0,8))
$version = (Select-String -LiteralPath "$root\src\main\resources\META-INF\neoforge.mods.toml" -Pattern '^version="([^"]+)"$' | Select-Object -First 1).Matches[0].Groups[1].Value
$runtime = (Get-Item -LiteralPath $Template).FullName
if (!(Select-String -LiteralPath "$runtime\eula.txt" -Pattern '^eula=true$' -Quiet)) { throw 'Use an existing, EULA-accepted local test runtime' }
$null = New-Item -ItemType Directory -Path "$work\mods"
foreach ($path in 'libraries','eula.txt','launch.args') {
    Copy-Item -LiteralPath "$runtime\$path" -Destination $work -Recurse
}
$names = @('architectury-*', 'cloth-config-*', 'curios-*', 'geckolib-*', 'kotlinforforge-*', 'superbwarfare-*', 'tacz-neoforge-*')
if ($WithRevive) { $names += @('CreativeCore_NEOFORGE_*', 'PlayerRevive_NEOFORGE_*', 'playerrevive_compat-*') }
foreach ($name in $names) {
    $file = @(Get-ChildItem -LiteralPath $Mods -File -Filter "$name.jar")
    if ($file.Count -ne 1) { throw "Expected one local dependency for $name" }
    Copy-Item -LiteralPath $file[0].FullName -Destination "$work\mods"
}
$fileName = "tacz_extras-$version-1.21.1-neoforge.jar"
if ($FromDemo) {
    # Pin both artifacts to the same client run even when another build is running locally.
    $demo = (Get-Item -LiteralPath $FromDemo).FullName
    if (!(Select-String -Quiet -LiteralPath "$demo\test.out" -Pattern 'PRONE DONE$')) {
        throw 'Choose a completed local test run'
    }
    Copy-Item -LiteralPath "$demo\mods\tacz_extras.jar" -Destination "$work\mods\$fileName"
    Copy-Item -LiteralPath "$demo\mods\extras-probe.jar" -Destination "$work\mods"
} else {
    Copy-Item -LiteralPath "$root\build\$fileName","$root\build\extras-probe.jar" -Destination "$work\mods"
}
@'
server-ip=127.0.0.1
server-port=0
level-name=prone-test
level-type=minecraft\:flat
generator-settings={"biome":"minecraft:plains","layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"lakes":false,"features":false}
online-mode=false
enable-rcon=false
enable-query=false
view-distance=2
simulation-distance=2
spawn-protection=0
generate-structures=false
max-players=1
'@ | Set-Content -LiteralPath "$work\server.properties" -Encoding ASCII
Write-Output "Local test in $work"
$proc = Start-Process -FilePath java -ArgumentList '-Dsvo.prone.dedicated=true','@launch.args' -WorkingDirectory $work -PassThru -WindowStyle Hidden -RedirectStandardOutput "$work\server.out" -RedirectStandardError "$work\server.err"
if (!$proc.WaitForExit(150000)) {
    $proc.Kill()
    throw "Timeout in $work"
}
$lines = Get-Content -LiteralPath "$work\server.out"
$lines | Where-Object { $_ -cmatch 'PRONE (PASS|DEDICATED)' }
if ($proc.ExitCode -ne 0 -or !($lines -cmatch 'PRONE DEDICATED DONE')) {
    Get-Content -LiteralPath "$work\server.err" -Tail 25
    throw "Dedicated test failed in $work"
}
