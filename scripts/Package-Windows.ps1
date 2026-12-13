param([string]$Destination=(Join-Path $PSScriptRoot '../dist'),[switch]$PortableOnly,[string]$RuntimeImage)
$ErrorActionPreference='Stop'
$project=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$destinationRoot=[IO.Path]::GetFullPath($Destination)
$jdk=if($env:JAVA_HOME){$env:JAVA_HOME}else{Split-Path (Split-Path (Get-Command jpackage.exe -ErrorAction Stop).Source)}
$jar=Join-Path $project 'syncmusic-client/target/syncmusic-client-2.0.0.jar'
if(-not (Test-Path -LiteralPath $jar)){throw '먼저 build.cmd로 빌드하세요.'}
$image=Join-Path $destinationRoot 'SyncMusic'
if(Test-Path -LiteralPath $image){throw "기존 배포본을 덮어쓰지 않습니다. 새 Destination을 지정하세요: $image"}
$inputDirectory=Join-Path $destinationRoot ('input-'+[Guid]::NewGuid().ToString('N'))
[IO.Directory]::CreateDirectory($inputDirectory)|Out-Null
try {
 Copy-Item -LiteralPath $jar -Destination $inputDirectory
 Copy-Item -LiteralPath (Join-Path $project 'syncmusic-client/target/lib') -Destination $inputDirectory -Recurse
 if($PortableOnly) {
  [IO.Directory]::CreateDirectory($image)|Out-Null
  Copy-Item -LiteralPath $inputDirectory -Destination (Join-Path $image 'app') -Recurse
  if($RuntimeImage) { Copy-Item -LiteralPath $RuntimeImage -Destination (Join-Path $image 'runtime') -Recurse }
  else {
   & (Join-Path $jdk 'bin/jlink.exe') --add-modules java.base,java.desktop,java.logging,java.net.http,java.naming,java.sql,jdk.crypto.ec,jdk.unsupported,jdk.zipfs,jdk.charsets,java.management,java.xml,java.scripting,jdk.httpserver --output (Join-Path $image 'runtime') --strip-debug --no-header-files --no-man-pages
   if($LASTEXITCODE -ne 0){throw 'Java 런타임 생성 실패'}
  }
  @'
@echo off
setlocal
start "" "%~dp0runtime\bin\javaw.exe" "-Dsyncmusic.portable=true" "-Dsyncmusic.tls.certificate=%~dp0server.cer" -cp "%~dp0app\syncmusic-client-2.0.0.jar;%~dp0app\lib\*" syncmusic.ClientMain %*
'@ | Set-Content -Encoding ascii (Join-Path $image 'SyncMusic.cmd')
 } else {
  & (Join-Path $jdk 'bin/jpackage.exe') --type app-image --name SyncMusic --app-version 2.0.0 --vendor SyncMusic --input $inputDirectory --dest $destinationRoot --main-jar syncmusic-client-2.0.0.jar --main-class syncmusic.ClientMain --add-modules ALL-MODULE-PATH --java-options '-Dsyncmusic.portable=true'
  if($LASTEXITCODE -ne 0){throw 'Windows app-image 생성 실패. 환경 권한 검사로 실패했다면 새 Destination에 -PortableOnly를 지정하세요.'}
 }
 @'
SyncMusic Windows 클라이언트

1. 이 폴더 전체를 유지하세요. Java 설치는 필요하지 않습니다.
2. 서버 운영자에게 받은 공개 인증서 server.cer를 실행 파일 옆에 복사하세요.
   서버 개인 키 server.p12 또는 DB 설정 파일을 전달받을 필요가 없습니다.
3. SyncMusic.exe 또는 SyncMusic.cmd를 더블클릭하고 설정에서 서버 주소와 포트 5555를 입력하세요.
4. 인증서에 등록된 주소와 실제 접속 주소가 같아야 합니다.
5. 친구 PC에서 TCP 5555/5556 연결이 가능해야 합니다.

캐시/개인 설정은 LOCALAPPDATA/SyncMusic에 저장합니다.
새 인증서로 갱신되면 서버 운영자와 지문을 확인한 후 server.cer를 교체하세요.
localhost 개발 테스트만: SYNCMUSIC_TRANSPORT=plain 환경변수를 명시할 수 있습니다.
'@ | Set-Content -Encoding utf8 (Join-Path $image '시작 안내.txt')
 Compress-Archive -LiteralPath $image -DestinationPath (Join-Path $destinationRoot 'SyncMusic-Windows-2.0.0.zip')
 Get-FileHash -LiteralPath (Join-Path $destinationRoot 'SyncMusic-Windows-2.0.0.zip') -Algorithm SHA256
} finally {
 $resolved=[IO.Path]::GetFullPath($inputDirectory)
 if($resolved.StartsWith($destinationRoot+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase) -and (Split-Path $resolved -Leaf).StartsWith('input-')) {
  Remove-Item -LiteralPath $resolved -Recurse -Force -ErrorAction SilentlyContinue
 }
}
