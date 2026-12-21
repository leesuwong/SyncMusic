# Run from project root with JAVA_HOME, PLAYWRIGHT_BROWSERS_PATH and MYSQL_BIN paths configured.
$ErrorActionPreference='Stop'
$bin=$env:MYSQL_BIN
$pass=[guid]::NewGuid().ToString('N')
$name='syncmusic_test_'+[guid]::NewGuid().ToString('N').Substring(0,8)
$dir=(New-Item -ItemType Directory -Path "server/target/$name").FullName
$proc=$null
$init=Join-Path $dir 'create.sql'
if(Get-NetTCPConnection -LocalPort 33764 -State Listen -ErrorAction SilentlyContinue){throw 'Port already in use'}
try {
 $env:LEGACY_COMPAT=(New-Item -ItemType Directory -Path "$dir/compat").FullName
 Copy-Item -LiteralPath docs/compat/db -Destination $env:LEGACY_COMPAT -Recurse
 Push-Location $env:LEGACY_COMPAT
 try {
  & "$env:JAVA_HOME/bin/jar.exe" xf ../../syncmusic-web-3.0.0.jar BOOT-INF/lib
  if($LASTEXITCODE){throw 'Build the JAR first'}
 }finally{Pop-Location}
 $sources=(Get-ChildItem docs/compat -Recurse -Filter '*.java').FullName
 & "$env:JAVA_HOME/bin/javac.exe" -encoding UTF-8 -cp "$env:LEGACY_COMPAT/BOOT-INF/lib/*" -d $env:LEGACY_COMPAT $sources
 if($LASTEXITCODE){throw 'Legacy compilation failed'}
 & "$bin/mysqld.exe" --no-defaults "--datadir=$dir/data" --initialize-insecure --mysqlx=OFF "--log-error=$dir/setup.log"
 if($LASTEXITCODE){throw 'DB initialization failed'}
 @"
ALTER USER 'root'@'localhost' IDENTIFIED BY '$pass';
CREATE DATABASE $name CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;
CREATE USER 'webtest'@'localhost' IDENTIFIED BY '$pass';
GRANT ALL PRIVILEGES ON $name.* TO 'webtest'@'localhost';
"@ | Set-Content -LiteralPath $init -Encoding ascii
 $proc=Start-Process -WindowStyle Hidden -FilePath "$bin/mysqld.exe" -ArgumentList "--no-defaults --datadir=`"$dir/data`" --log-error=`"$dir/server.log`" --port=33764 --bind-address=127.0.0.1 --mysqlx=OFF --init-file=`"$init`"" -PassThru
 $env:MYSQL_PWD=$pass
 $env:SYNC_DB_URL="jdbc:mysql://127.0.0.1:33764/${name}?sslMode=REQUIRED&connectionTimeZone=UTC"
 $env:SYNC_DB_USER='webtest'
 $env:SYNC_DB_PASSWORD=$pass
 $env:TEST_DB=$name
 $env:TEST_MYSQL="$bin/mysql.exe"
 $env:LEGACY_TEST="1"
 for($n=0;$n -lt 40;$n++){
   if($proc.HasExited){throw 'DB boot failed'}
   Start-Sleep -Milliseconds 400
   & $env:TEST_MYSQL --no-defaults --host=127.0.0.1 --port=33764 -uwebtest $name -e "SELECT 1" *> $null
   if(!$LASTEXITCODE){break}
 }
 if($LASTEXITCODE){throw 'DB not ready'}
 Remove-Item -LiteralPath $init
 Push-Location web
 try{node signin.mjs; if($LASTEXITCODE){throw 'Legacy test failed'}}finally{Pop-Location}
}finally{
 if(Test-Path -LiteralPath $init){Remove-Item -LiteralPath $init}
 if($proc -and !$proc.HasExited){
  & "$bin/mysqladmin.exe" --no-defaults --host=127.0.0.1 --port=33764 -uroot shutdown
  if(!$proc.WaitForExit(10000)){Stop-Process -InputObject $proc}
 }
 $env:MYSQL_PWD=$null
 $env:SYNC_DB_PASSWORD=$null
}