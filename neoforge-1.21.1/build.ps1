param(
    [switch] $WithTests,
    [string] $Libraries = (Join-Path $env:APPDATA 'PrismLauncher\libraries'),
    [string] $Mods = (Join-Path $env:APPDATA 'PrismLauncher\instances\1.21.1\minecraft\mods')
)
$ErrorActionPreference = 'Stop'
$paths = @(
    'net\neoforged\neoforge\21.1.268\neoforge-21.1.268-client.jar'
    'net\neoforged\neoforge\21.1.268\neoforge-21.1.268-universal.jar'
    'net\minecraft\client\1.21.1-20240808.144430\client-1.21.1-20240808.144430-srg.jar'
    'net\neoforged\bus\8.0.5\bus-8.0.5.jar'
    'net\neoforged\fancymodloader\loader\4.0.45\loader-4.0.45.jar'
    'net\neoforged\mergetool\2.0.0\mergetool-2.0.0-api.jar'
    'net\fabricmc\sponge-mixin\0.16.4+mixin.0.8.7\sponge-mixin-0.16.4+mixin.0.8.7.jar'
    'com\mojang\authlib\6.0.54\authlib-6.0.54.jar'
    'com\mojang\brigadier\1.3.10\brigadier-1.3.10.jar'
    'com\mojang\datafixerupper\8.0.16\datafixerupper-8.0.16.jar'
    'com\google\guava\guava\32.1.2-jre\guava-32.1.2-jre.jar'
    'com\google\code\findbugs\jsr305\3.0.2\jsr305-3.0.2.jar'
    'io\netty\netty-common\4.1.97.Final\netty-common-4.1.97.Final.jar'
    'io\netty\netty-buffer\4.1.97.Final\netty-buffer-4.1.97.Final.jar'
    'com\electronwill\night-config\core\3.8.3\core-3.8.3.jar'
    'org\slf4j\slf4j-api\2.0.9\slf4j-api-2.0.9.jar'
    'com\google\code\gson\gson\2.10.1\gson-2.10.1.jar'
    'it\unimi\dsi\fastutil\8.5.12\fastutil-8.5.12.jar'
    'org\joml\joml\1.10.5\joml-1.10.5.jar'
)
$classpath = foreach ($path in $paths) {
    (Get-Item -LiteralPath (Join-Path $Libraries $path)).FullName
}
$ta = (Get-Item -LiteralPath (Join-Path $Mods 'tacz-neoforge-1.21.1-1.2.0-hotfix2.jar')).FullName
if ((Get-FileHash -LiteralPath $ta).Hash -ne 'b7e1ce718ae38d62fa20d50708038265128350c1f9b363c21ca084613c8d6ce1') {
    throw 'Expected NeoForge TaCZ 1.2.0-hotfix2 for Minecraft 1.21.1'
}
$classpath += $ta
$classpath += (Get-Item -LiteralPath (Join-Path $Mods 'superbwarfare-0.8.9.2-hotfix-mc1.21.1-e0c2b27f.jar')).FullName
$classpath += (Get-Item -LiteralPath (Join-Path $Mods 'geckolib-neoforge-1.21.1-4.9.2.jar')).FullName
$classpath += (Get-Item -LiteralPath (Join-Path $Libraries 'org\lwjgl\lwjgl-glfw\3.3.3\lwjgl-glfw-3.3.3.jar')).FullName
$deps = New-Item -Force -ItemType Directory -Path "$PSScriptRoot\build\deps"
Add-Type -AssemblyName System.IO.Compression.FileSystem
function Copy-EmbeddedLibrary([string]$Source, [string]$Name) {
    $file = Join-Path $deps.FullName $Name
    $zip = [IO.Compression.ZipFile]::OpenRead($Source)
    try {
        $entry = $zip.GetEntry("META-INF/jarjar/$Name")
        [IO.Compression.ZipFileExtensions]::ExtractToFile($entry,$file,$true)
    } finally { $zip.Dispose() }
    return $file
}
$classpath += Copy-EmbeddedLibrary $ta 'luaj-core-3.0.8-figura.jar'
$classpath += Copy-EmbeddedLibrary (Join-Path $Mods 'kotlinforforge-5.13.0-all.jar') 'kotlin-stdlib-2.4.21.jar'
$classpath += Copy-EmbeddedLibrary $classpath[1] 'mixinextras-neoforge-0.5.5.jar'

function Build-ExtrasJar([string]$SourceRoot, [string]$OutputJar) {
    $sources = (Get-ChildItem -LiteralPath "$SourceRoot\java" -Recurse -File -Filter '*.java' | Sort-Object FullName).FullName
    $classes = Join-Path $PSScriptRoot ('build\classes-' + [guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $classes | Out-Null
    & javac -proc:none --release 21 -encoding UTF-8 -classpath ($classpath -join ';') -d $classes @sources
    if ($LASTEXITCODE -ne 0) { throw 'Compilation failed' }
    & jar --create --file $OutputJar --date=2026-01-01T00:00:00Z -C $classes . -C "$SourceRoot\resources" .
    if ($LASTEXITCODE -ne 0) { throw 'Packaging failed' }
    Get-FileHash -LiteralPath $OutputJar | Format-List Path,Hash
}
$version = (Select-String -LiteralPath "$PSScriptRoot\src\main\resources\META-INF\neoforge.mods.toml" -Pattern '^version="([^"]+)"$' | Select-Object -First 1).Matches[0].Groups[1].Value
$target = "$PSScriptRoot\build\tacz_extras-$version-1.21.1-neoforge.jar"
Build-ExtrasJar "$PSScriptRoot\src\main" $target
if ($WithTests) {
    $classpath += $target
    $classpath += Copy-EmbeddedLibrary (Join-Path $Mods 'kotlinforforge-5.13.0-all.jar') 'kotlinx-serialization-core-jvm-1.13.0.jar'
    $classpath += (Get-Item -LiteralPath (Join-Path $Libraries 'io\netty\netty-codec\4.1.97.Final\netty-codec-4.1.97.Final.jar')).FullName
    $classpath += (Get-ChildItem -LiteralPath $Mods -Filter 'PlayerRevive_NEOFORGE_*.jar' -File).FullName
    $classpath += (Get-ChildItem -LiteralPath $Mods -Filter 'CreativeCore_NEOFORGE_*.jar' -File).FullName
    $classpath += (Get-Item -LiteralPath (Join-Path $Libraries 'org\apache\commons\commons-lang3\3.14.0\commons-lang3-3.14.0.jar')).FullName
    $out = New-Item -Force -ItemType Directory -Path "$PSScriptRoot\build\tests"
    & javac -proc:none --release 21 -encoding UTF-8 -classpath ($classpath -join ';') -d $out.FullName "$PSScriptRoot\test\sound\ShotProfileTest.java" "$PSScriptRoot\test\sound\ShotAcousticsTest.java" "$PSScriptRoot\test\tracers\TracerWidthTest.java" "$PSScriptRoot\test\vehicles\PickupCoverTest.java"
    if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed' }
    & java -cp "$target;$out" ShotProfileTest
    if ($LASTEXITCODE -ne 0) { throw 'Sound tests failed' }
    & java -cp "$out;$($classpath -join ';')" ShotAcousticsTest
    if ($LASTEXITCODE -ne 0) { throw 'Spatial sound tests failed' }
    & java -cp "$target;$out" io.github.thefakedevs.taczextras.client.TracerWidthTest
    if ($LASTEXITCODE -ne 0) { throw 'Tracer width tests failed' }
    & java -cp "$out;$($classpath -join ';')" PickupCoverTest
    if ($LASTEXITCODE -ne 0) { throw 'Pickup passenger cover tests failed' }
    Build-ExtrasJar "$PSScriptRoot\test\src\main" "$PSScriptRoot\build\extras-probe.jar"
}
