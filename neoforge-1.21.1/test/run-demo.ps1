param(
    [string] $Prism = (Join-Path $env:APPDATA 'PrismLauncher'),
    [string] $Mods = (Join-Path $Prism 'instances\1.21.1\minecraft\mods'),
    [switch] $Arsenal,
    [switch] $Natural,
    [switch] $NoSlot,
    [switch] $Tracers
)
# Isolated demo with no account, saves, options or instance config inherited.
$ErrorActionPreference = 'Stop'
$root = (Get-Item "$PSScriptRoot\..").FullName
$work = "$root\build\demo"
if ($Tracers) {
    if ($Arsenal -or $Natural -or $NoSlot) { throw 'Choose just one test suite' }
    $work = "$root\build\tracers-$(Get-Date -Format 'yyyyMMdd-HHmmss')"
}
if ($Arsenal) { $work = "$root\build\audit-final" }
if ($Natural) { $Arsenal=$true; $work = "$root\build\audit-natural" }
if ($NoSlot) {
    if ($Natural) {throw 'Choose either natural reload or missing-slot audit'}
    $Arsenal=$true
    $work = "$root\build\audit-no-slot"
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
$runtime = (Get-ChildItem -LiteralPath $Mods -File -Filter '*.jar' | Where-Object Name -NotLike 'tacz_extras*.jar')
$expected = @($runtime.Name) + @('tacz_extras.jar','extras-probe.jar')
$stale = Get-ChildItem -LiteralPath "$work\mods" -Filter '*.jar' -File | Where-Object Name -NotIn $expected
if ($stale) { throw "Stale mod in the disposable demo folder. Move build\demo before starting another profile." }
foreach ($mod in $runtime) {
    $dest = "$work\mods\$($mod.Name)"
    if (!(Test-Path -LiteralPath $dest) -or ((Get-FileHash -LiteralPath $dest).Hash -ne (Get-FileHash -LiteralPath $mod.FullName).Hash)) {
        Copy-Item -LiteralPath $mod.FullName -Destination $dest -Force
    }
}
Copy-Item -LiteralPath "$root\build\tacz_extras-1.2.0-test.3.1-1.21.1-neoforge.jar" -Destination "$work\mods\tacz_extras.jar" -Force
$vehicles = 'kubejs\data\mcsp\sbw\vehicles'
$null = New-Item -ItemType Directory -Force "$work\$vehicles"
foreach ($file in 'm1a2.json','m1a2_sep.json','m1a2_sand.json','m1a2_sep_sand.json') {
    Copy-Item -LiteralPath "$(Split-Path $Mods)\$vehicles\$file" -Destination "$work\$vehicles" -Force
}
Copy-Item -LiteralPath "$root\build\extras-probe.jar" -Destination "$work\mods\extras-probe.jar" -Force
if ($Arsenal) {
    $null=New-Item -ItemType Directory -Force "$work\config"
    Get-ChildItem -LiteralPath "$(Split-Path $Mods)\config" -File -Filter 'tacz*.toml' |Copy-Item -Destination "$work\config" -Force
    if((Get-FileHash -LiteralPath "$work\mods\tacz_extras.jar").Hash -ne (Get-FileHash -LiteralPath "$Mods\tacz_extras-1.2.0-test.3.1-1.21.1-neoforge.jar").Hash){throw 'Wrong Extras build'}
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
$cli | ForEach-Object {'"'+$_.Replace('\','/')+'"'} | Set-Content -LiteralPath "$work\launch.args" -Encoding ASCII
# Keep space for Sodium's NVIDIA command line replacement on Windows.
$launchArguments = if ($Tracers) { @(('-Dsvo.tracers.launchPadding=' + ('0' * 256)), '@launch.args') } else { '@launch.args' }
$proc = Start-Process -FilePath 'java' -ArgumentList $launchArguments -WorkingDirectory $work -PassThru -WindowStyle Hidden `
    -RedirectStandardOutput "$work\test.out" -RedirectStandardError "$work\test.err"
$proc.Id | Set-Content "$work\game.pid"
Write-Output "Demo $($proc.Id), $($runtime.Count) existing mods. Output in $work"
if (!$proc.WaitForExit(240000)) {
    if ($Tracers) { $proc.Kill() }
    throw "Demo $($proc.Id) did not finish in four minutes. See $work\test.out"
}
$result = Get-Content -LiteralPath "$work\test.out"
if ($Tracers) {
    $result | Where-Object { $_ -cmatch 'TRACERS (PASS|DONE)' }
    if ($proc.ExitCode -ne 0 -or !($result -cmatch 'TRACERS DONE$')) { throw 'Tracer test failed' }
    return
}
$result | Where-Object { $_ -cmatch '^EXTRAS ' }
if ($proc.ExitCode -ne 0 -or !($result -cmatch '^EXTRAS DONE ')) { throw 'Demo failed to finish' }
if ($Arsenal -and !($result -cmatch '^ARSENAL DONE ')) {throw 'No arsenal result'}
if ($NoSlot) {
    $count=@($result -cmatch '^ARSENAL SLOT_PHOTO .* fired=[1-9]\d* frames=[1-9]\d*').Count
    if ($count -ne 24 -or !($result -cmatch '^ARSENAL MATRIX passed=24/24 ')) {throw "Missing-slot audit failed, client shots $count/24"}
}
foreach ($test in 'bullet_ignore','bullet ray trace','crawl-server','crawl-client','target hit','target reset','aim','bolt','bolt-client','sound','impacts','feedback') {
    if (!($result -cmatch ("^EXTRAS PASS " + [regex]::Escape($test) + "( |$)"))) { throw "Missing $test result" }
}
