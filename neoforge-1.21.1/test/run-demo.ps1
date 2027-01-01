param(
    [string] $Prism = (Join-Path $env:APPDATA 'PrismLauncher'),
    [string] $Mods = (Join-Path $Prism 'instances\1.21.1\minecraft\mods'),
    [switch] $Arsenal,
    [switch] $Natural,
    [switch] $NoSlot,
    [switch] $Underbarrel,
    [switch] $Family,
    [switch] $Sprint,
    [switch] $Vehicle,
    [switch] $Prone,
    [switch] $Observer,
    [switch] $Tracers,
    [switch] $Crouch,
    [switch] $Wide,
    [switch] $StandingOnly,
    [switch] $MotionOnly,
    [switch] $GaitLog,
    [switch] $Minimal,
    [switch] $Capture,
    [switch] $Fresh,
    [switch] $Play
)
# Isolated demo with no account, saves, options or instance config inherited.
$ErrorActionPreference = 'Stop'
$root = (Get-Item "$PSScriptRoot\..").FullName
$work = "$root\build\demo"
if ($Arsenal) { $work = "$root\build\audit-final" }
if ($Tracers) { $work = "$root\build\tracers"; $Fresh = $true }
if ($Natural) { $Arsenal=$true; $work = "$root\build\audit-natural" }
if ($NoSlot) {
    if ($Natural) {throw 'Choose either natural reload or missing-slot audit'}
    $Arsenal=$true
    $work = "$root\build\audit-no-slot"
}
if (($Sprint -and ($Play -or $Family)) -or ($Vehicle -and ($Play -or $Family -or $Sprint))) {
    throw 'Choose just one underbarrel scenario'
}
if (($Play -and !$Prone) -or $Family -or $Sprint -or $Vehicle) { $Underbarrel = $true }
if ($Tracers -and ($Prone -or $Arsenal -or $Underbarrel)) { throw 'Choose just one test suite' }
if ($Observer) {
    if ($Prone -or $Arsenal -or $Underbarrel -or $Tracers) { throw 'Run the observer with the baseline checks only' }
    $Fresh = $true
}
if ($Prone) {
    if ($Arsenal -or $Underbarrel) { throw 'Choose just one test suite' }
    $work = "$root\build\prone-test-$(Get-Date -Format 'yyyyMMdd-HHmmss')"
    if ($Play) { $work = "$root\build\prone-play-$(Get-Date -Format 'yyyyMMdd-HHmmss')" }
}
if ($Underbarrel) {
    if ($Arsenal) { throw 'Choose underbarrel or arsenal' }
    $name = if ($Play) { 'play' } else { 'test' }
    $work = "$root\build\underbarrel-$name-$(Get-Date -Format 'yyyyMMdd-HHmmss')"
} elseif ($Fresh) {
    $work = "$work-$(Get-Date -Format 'yyyyMMdd-HHmmss')"
}
if ($Crouch) {
    if ($Arsenal -or $Tracers -or $Underbarrel -or $Play -or $Prone -or $Observer) { throw 'Choose only the crouch suite' }
    $work = "$root\build\crouch-$(Get-Date -Format 'yyyyMMdd-HHmmss')"
    $Minimal = $true
}
$lib = Join-Path $Prism 'libraries'
$mc = Get-Content "$Prism\meta\net.minecraft\1.21.1.json" -Raw | ConvertFrom-Json
$neo = Get-Content "$Prism\meta\net.neoforged\21.1.268.json" -Raw | ConvertFrom-Json
$lwjgl = Get-Content "$Prism\meta\org.lwjgl3\3.3.3.json" -Raw | ConvertFrom-Json
$nf = "$lib\net\neoforged\neoforge\21.1.268"
$meta = tar -xOf "$nf\neoforge-21.1.268-installer.jar" version.json | ConvertFrom-Json
if (!$meta.mainClass) { throw 'NeoForge launcher metadata missing' }
$null = New-Item -ItemType Directory -Force "$work\mods"
if (Test-Path "$work\game.pid") {
    $old = Get-Content "$work\game.pid"
    if (Get-Process -Id $old -ErrorAction SilentlyContinue) { throw "Previous test process $old still running" }
}
$runtime = (Get-ChildItem -LiteralPath $Mods -File -Filter '*.jar' | Where-Object Name -NotMatch '^(tacz_extras|svoentry)-')
if ($Minimal) {
    if (!$Prone -and !$Tracers -and !$Crouch) { throw 'Minimal requires a prone, crouch or tracer test' }
    $runtime = @($runtime | Where-Object Name -Match '^(architectury-|cloth-config-|curios-|geckolib-|kotlinforforge-|superbwarfare-|tacz-neoforge-|player-animation-lib-|CreativeCore_NEOFORGE_|PlayerRevive_NEOFORGE_|playerrevive_compat-)')
}
$expected = @($runtime.Name) + @('tacz_extras.jar','extras-probe.jar')
$stale = Get-ChildItem -LiteralPath "$work\mods" -Filter '*.jar' -File | Where-Object Name -NotIn $expected
if ($stale) { throw "Stale mod in the disposable demo folder. Move build\demo before starting another profile." }
foreach ($mod in $runtime) {
    $dest = "$work\mods\$($mod.Name)"
    if (!(Test-Path -LiteralPath $dest) -or ((Get-FileHash -LiteralPath $dest).Hash -ne (Get-FileHash -LiteralPath $mod.FullName).Hash)) {
        Copy-Item -LiteralPath $mod.FullName -Destination $dest -Force
    }
}
$version = (Select-String -LiteralPath "$root\src\main\resources\META-INF\neoforge.mods.toml" -Pattern '^version="([^"]+)"$' | Select-Object -First 1).Matches[0].Groups[1].Value
$extras = "$root\build\tacz_extras-$version-1.21.1-neoforge.jar"
$probe = "$root\build\extras-probe.jar"
Copy-Item -LiteralPath $extras -Destination "$work\mods\tacz_extras.jar" -Force
if (!$Crouch) {
    $vehicles = 'kubejs\data\mcsp\sbw\vehicles'
    $null = New-Item -ItemType Directory -Force "$work\$vehicles"
    foreach ($file in 'm1a2.json','m1a2_sep.json','m1a2_sand.json','m1a2_sep_sand.json') {
        Copy-Item -LiteralPath "$(Split-Path $Mods)\$vehicles\$file" -Destination "$work\$vehicles" -Force
    }
}
Copy-Item -LiteralPath $probe -Destination "$work\mods\extras-probe.jar" -Force
if ($Arsenal) {
    $null=New-Item -ItemType Directory -Force "$work\config"
    Get-ChildItem -LiteralPath "$(Split-Path $Mods)\config" -File -Filter 'tacz*.toml' |Copy-Item -Destination "$work\config" -Force
    if((Get-FileHash -LiteralPath "$work\mods\tacz_extras.jar").Hash -ne (Get-FileHash -LiteralPath $extras).Hash){throw 'Wrong Extras build'}
}
@'
version:3955
lang:ru_ru
guiScale:2
renderDistance:3
simulationDistance:5
pauseOnLostFocus:false
tutorialStep:none
onboardAccessibility:false
soundCategory_master:0.0
maxFps:60
enableVsync:false
'@ | Set-Content -LiteralPath "$work\options.txt" -Encoding ASCII
$paths = [ordered]@{}
foreach ($item in ($neo.libraries + $mc.libraries + $lwjgl.libraries)) {
    if ($item.name -match 'ForgeWrapper|linux|macos|windows-(x86|arm64)|java-objc-bridge') {continue}
    $g,$a,$v,$tag = $item.name.Split(':')
    $key = "$g/$a/$tag"
    if ($paths.Contains($key)) {continue}
    $classifier = if ($tag) {"-$tag"}else{''}
    $file = "$lib\$($g.Replace('.','\'))\$a\$v\$a-$v$classifier.jar"
    if (!(Test-Path -LiteralPath $file)) {throw "Missing $file"}
    $paths[$key] = $file
}
$libUnix = $lib.Replace('\','/')
$jvm = foreach ($arg in $meta.arguments.jvm) {
    $arg.Replace('${library_directory}',$libUnix).Replace('${version_name}','1.21.1').Replace('${classpath_separator}',';')
}
$cli = @('-Xms512m','-Xmx4900m','-XX:ActiveProcessorCount=6','-Dsvo.extras.test=true','-Dfile.encoding=UTF-8') + $jvm +
    @('-cp',($paths.Values -join ';'),$meta.mainClass,'--username','SvoPackDemo','--version','1.21.1','--gameDir',$work,
    '--assetsDir',"$Prism\assets",'--assetIndex',$mc.assetIndex.id,'--uuid','68a38f77e1b74c51b5982c26292c6ac2',
    '--accessToken','0','--userType','legacy','--versionType','release','--demo','--width','840','--height','480',
    '--fml.neoForgeVersion','21.1.268','--fml.fmlVersion','4.0.45','--fml.mcVersion','1.21.1',
    '--fml.neoFormVersion','20240808.144430','--launchTarget','forgeclient')
if ($Arsenal) {
    $cli[$cli.IndexOf('--width')+1]='1440'
    $cli[$cli.IndexOf('--height')+1]='810'
    $cli=@('-Dsvo.arsenal.test=true')+$cli
    if ($NoSlot) { $cli=@('-Dsvo.arsenal.noSlot=true')+$cli }
    if ($Natural) {
        $cli=@('-Dsvo.arsenal.natural=true')+$cli
        $clientConfig=Join-Path $work 'config\tacz-client.toml'
        $text=(Get-Content -LiteralPath $clientConfig -Raw).Replace('HoldToAim = true','HoldToAim = false')
        [IO.File]::WriteAllText($clientConfig,$text,[Text.UTF8Encoding]::new($false))
    }
}
if ($Underbarrel) {
    if (!$Play) {
        # Dynamic FPS can reuse the same frame for an entire second in a hidden window.
        $null = New-Item -ItemType Directory -Force "$work\config"
        Set-Content -LiteralPath "$work\config\dynamic_fps.json" -Encoding ASCII -Value '{"enabled":false}'
    }
    (Get-Content -LiteralPath "$work\options.txt") -replace '^renderDistance:3$', 'renderDistance:7' |
        Set-Content -LiteralPath "$work\options.txt" -Encoding ASCII
    Add-Content -LiteralPath "$work\options.txt" -Encoding ASCII -Value 'chatVisibility:2'
    # Keep TaCZ's sight switch where the player configured it without importing the rest of the profile.
    $profileOptions = Join-Path (Split-Path $Mods) 'options.txt'
    if (Test-Path -LiteralPath $profileOptions) {
        $binding = Get-Content -LiteralPath $profileOptions |
            Where-Object { $_ -match '^key_key\.tacz\.zoom\.desc:key\.(keyboard|mouse)\.[a-z0-9.]+$' } |
            Select-Object -First 1
        if ($binding -and $binding -notmatch 'unknown$') {
            Add-Content -LiteralPath "$work\options.txt" -Encoding ASCII -Value $binding
        }
    }
    $cli[$cli.IndexOf('--width')+1]='1440'
    $cli[$cli.IndexOf('--height')+1]='810'
    $flag = if ($Play) { '-Dsvo.underbarrel.play=true' } else { '-Dsvo.underbarrel.test=true' }
    $cli = @($flag) + $cli
    if ($Family) { $cli = @('-Dsvo.underbarrel.family=true') + $cli }
    if ($Sprint) { $cli = @('-Dsvo.underbarrel.sprint=true') + $cli }
    if ($Vehicle) {
        $cli = @('-Dsvo.underbarrel.vehicle=true') + $cli
        # Replay the launcher defaults in the disposable demo without SvoEntry's auto-connect.
        $preset = Join-Path (Split-Path $Mods) 'svo-profile/keys.properties'
        if (Test-Path -LiteralPath $preset) {
            $bindings = Get-Content -LiteralPath $preset | Where-Object {
                $_ -match '^[\w.\-]+=key\.(keyboard|mouse)\.[\w.\-]+(:(ALT|SHIFT|CONTROL))?$'
            } | ForEach-Object { 'key_' + ($_ -replace '=', ':') }
            if ($bindings) { Add-Content -LiteralPath "$work/options.txt" -Encoding ASCII -Value $bindings }
        }
    }
    if ($Capture -and !$Play) {
        $null = New-Item -ItemType Directory -Force "$work\frames"
        $cli = @('-Dsvo.underbarrel.capture=true') + $cli
    }
    if ($Play) {
        (Get-Content -LiteralPath "$work\options.txt") -replace '^soundCategory_master:0\.0$', 'soundCategory_master:0.6' |
            Set-Content -LiteralPath "$work\options.txt" -Encoding ASCII
    }
}
if ($Tracers) {
    $null = New-Item -ItemType Directory -Force "$work\config"
    Set-Content -LiteralPath "$work\config\fml.toml" -Encoding ASCII -Value 'earlyWindowControl = false'
    Set-Content -LiteralPath "$work\config\dynamic_fps.json" -Encoding ASCII -Value '{"enabled":false}'
    (Get-Content -LiteralPath "$work\options.txt") -replace '^renderDistance:3$', 'renderDistance:24' -replace '^maxFps:60$', 'maxFps:30' |
        Set-Content -LiteralPath "$work\options.txt" -Encoding ASCII
    $cli[$cli.IndexOf('--width')+1]='1920'
    $cli[$cli.IndexOf('--height')+1]='1080'
    $cli=@('-Dsvo.tracers.test=true')+$cli
}
if ($Observer) {
    $null = New-Item -ItemType Directory -Force "$work\config"
    Set-Content -LiteralPath "$work\config\fml.toml" -Encoding ASCII -Value 'earlyWindowControl = false'
    Set-Content -LiteralPath "$work\config\dynamic_fps.json" -Encoding ASCII -Value '{"enabled":false}'
    $cli=@('-Dsvo.prone.observer=true')+$cli
}
if ($Prone) {
    $null = New-Item -ItemType Directory -Force "$work\config"
    if ($Minimal) { $cli[1]='-Xmx2900m' }
    Set-Content -LiteralPath "$work\config\dynamic_fps.json" -Encoding ASCII -Value '{"enabled":false}'
    $cli[$cli.IndexOf('--width')+1]='1280'
    $cli[$cli.IndexOf('--height')+1]='720'
    if ($Play) {
        $cli=@('-Dsvo.prone.play=true')+$cli
        $cli[$cli.IndexOf('--width')+1]='1440'
        $cli[$cli.IndexOf('--height')+1]='810'
        (Get-Content -LiteralPath "$work\options.txt") -replace '^soundCategory_master:0\.0$', 'soundCategory_master:0.4' -replace '^renderDistance:3$', 'renderDistance:6' |
            Set-Content -LiteralPath "$work\options.txt" -Encoding ASCII
        Add-Content -LiteralPath "$work\options.txt" -Encoding ASCII -Value @(
            'key_key.tacz.crawl.desc:key.keyboard.c',
            'key_key.superbwarfare.free_camera:key.keyboard.unknown',
            'key_key.togglePerspective:key.keyboard.f5'
        )
    } else {
        $cli=@('-Dsvo.prone.test=true')+$cli
    }
    if ($StandingOnly) { $cli=@('-Dsvo.standing.only=true')+$cli }
    if ($MotionOnly) { $cli=@('-Dsvo.motion.sample=true')+$cli }
    if ($GaitLog) { $cli=@('-Dsvo.gait.log=true')+$cli }
    if ($Capture) { $cli=@('-Dsvo.prone.capture=true')+$cli }
}
if ($Crouch) {
    $null = New-Item -ItemType Directory -Force "$work\config"
    Set-Content -LiteralPath "$work\config\fml.toml" -Encoding ASCII -Value 'earlyWindowControl = false'
    $cli[1]='-Xmx2900m'
    $cli[$cli.IndexOf('--width')+1]='1280'
    $cli[$cli.IndexOf('--height')+1]='720'
    $cli = @('-Dsvo.crouch.test=true','-Dsvo.crouch.extra=true')+$cli
    if ($Wide) {
        $cli[$cli.IndexOf('--uuid')+1]='68a38f77e1b74c51b5982c26292c6acb'
        $cli = @('-Dsvo.crouch.wide=true')+$cli
    }
    if ($Capture) { $cli = @('-Dsvo.crouch.capture=true')+$cli }
}
$cli | ForEach-Object {'"'+$_.Replace('\','/')+'"'} | Set-Content -LiteralPath "$work\launch.args" -Encoding ASCII
$windowStyle = if ($Play) { 'Normal' } else { 'Hidden' }
$javaLauncher = if ($Play) { 'javaw' } else { 'java' }
# A short @launch.args can overflow Sodium's NVIDIA command line replacement on Windows.
$argFile = '"@{0}\launch.args"' -f $work
$proc = Start-Process -FilePath $javaLauncher -ArgumentList $argFile -WorkingDirectory $work -PassThru -WindowStyle $windowStyle `
    -RedirectStandardOutput "$work\test.out" -RedirectStandardError "$work\test.err"
$proc.Id | Set-Content "$work\game.pid"
Write-Output "Demo $($proc.Id), $($runtime.Count) existing mods. Output in $work"
if ($Play) {
    $proc.WaitForExit()
    if ($proc.ExitCode -ne 0) { throw "Minecraft exited with $($proc.ExitCode). See $work\test.out" }
    return
}
$testSeconds = if ($Prone -or $Crouch) { 360 } else { 240 }
if (!$proc.WaitForExit($testSeconds * 1000)) {
    if ($Crouch -or $Prone -or $Tracers) { $proc.Kill() }
    throw "Demo $($proc.Id) did not finish within $testSeconds seconds. See $work\test.out"
}
# Some launchers wrap System.out in NeoForge log prefixes while others print it verbatim.
$result = (Get-Content -LiteralPath "$work\test.out") -creplace '^\[.*?\[STDOUT/\]: \[dev\.svocraft\.test\.[^\]]+\]: ', ''
if ($Crouch) {
    $result | Where-Object { $_ -cmatch '^CROUCH (RESULTS|DONE)|^SHIFT PASS' }
    if ($proc.ExitCode -ne 0 -or !($result -cmatch '^CROUCH DONE$')) { throw "Crouch test failed. See $work\test.out" }
    return
}
if ($Tracers) {
    $result | Where-Object { $_ -cmatch '^TRACERS (PASS|DONE)' }
    if ($proc.ExitCode -ne 0 -or !($result -cmatch '^TRACERS DONE$')) { throw 'Tracer test failed' }
    return
}
if ($Prone) {
    $result | Where-Object { $_ -cmatch '^PRONE (PASS|DEDICATED|DONE|TRAVEL|DEVIATION|STANDING SAMPLES)' }
    if ($proc.ExitCode -ne 0 -or !($result -cmatch '^PRONE DONE$')) { throw 'Prone test failed' }
    return
}
if ($Underbarrel) {
    $result | Where-Object { $_ -cmatch '^UNDERBARREL PASS |^UB_FLIGHT |^UB_SPRINT ' }
    if ($result -match 'Saving entity NBT|Exception stopping the server|Encountered an unexpected exception') {
        throw "Underbarrel test world failed to save or stop. See $work\test.out"
    }
    if ($proc.ExitCode -ne 0 -or !($result -cmatch '^UNDERBARREL DONE$')) { throw 'Underbarrel test failed' }
    return
}
$result | Where-Object { $_ -cmatch '^EXTRAS ' }
if ($proc.ExitCode -ne 0 -or !($result -cmatch '^EXTRAS DONE ')) { throw 'Demo failed to finish' }
if ($Observer -and !($result -cmatch '^EXTRAS PASS SBW observer ')) { throw 'Missing remote SBW body check' }
if ($Arsenal -and !($result -cmatch '^ARSENAL DONE ')) {throw 'No arsenal result'}
if ($NoSlot) {
    $count=@($result -cmatch '^ARSENAL SLOT_PHOTO .* fired=[1-9]\d* frames=[1-9]\d*').Count
    if ($count -ne 24 -or !($result -cmatch '^ARSENAL MATRIX passed=24/24 ')) {throw "Missing-slot audit failed, client shots $count/24"}
}
foreach ($test in 'bullet_ignore','bullet ray trace','crawl-server','crawl-client','target hit','target reset','aim','bolt','bolt-client','sound','impacts','feedback') {
    if (!($result -cmatch ("^EXTRAS PASS " + [regex]::Escape($test) + "( |$)"))) { throw "Missing $test result" }
}
