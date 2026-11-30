# ============================================================
# One-click deploy (frontend /dd + backend /snapshot, SSH key auth)
# Run:  powershell -ExecutionPolicy Bypass -File deploy/deploy.ps1
#
# One-time setup (needs server password once):
#   1) Generate local key:      ssh-keygen -t rsa -b 4096   (press Enter for all)
#   2) Push pubkey to server (PowerShell has no ssh-copy-id, use pipe):
#      Get-Content "$env:USERPROFILE\.ssh\id_rsa.pub" | ssh "${ServerUser}@${ServerHost}" "mkdir -p ~/.ssh && cat >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys"
#   After that this script runs fully unattended.
# ============================================================

# ---------- CONFIG (edit to match your env) ----------
$ServerHost = "192.168.0.85"                                  # server IP (same host for /dd and /snapshot)
$ServerUser = "tiptop"                                        # SSH login user
$SshPort    = 22                                              # SSH port (usually 22, NOT 85)
$WebappsDir = "/u1/tomcat/webapps"                            # Tomcat webapps absolute path
$Jdk17Home  = "E:\jdk-17.0.20.1"                              # JDK for backend build (project needs 17)
$BackendDir = "e:/xx/maven/maven-web1/maven-web1/spring-mybatis-quickstart/spring-mybatis-quickstart"  # dir containing pom.xml
$FrontendDir= "e:/xx/maven/maven-web1/maven-web1/spring-mybatis-quickstart/dd"                          # Vue project dir
# Tomcat restart command (executed on server); leave "" if war hot-deploy is enough
$TomcatRestartCmd = ""
# ------------------------------------------------------

$ErrorActionPreference = "Stop"
# NOTE: ssh/scp options must be passed as SEPARATE args. Bundling them into one
# string var makes PowerShell pass it as a single argument -> ssh fails with
# "keyword stricthostkeychecking extra arguments at end of line".

function Step($msg) { Write-Host "`n==> $msg" -ForegroundColor Cyan }

# 1) Build frontend
Step "frontend: npm run build -> $FrontendDir/dist"
Push-Location $FrontendDir
try { npm run build } finally { Pop-Location }
if (-not (Test-Path "$FrontendDir/dist/index.html")) { throw "frontend build failed: dist/index.html not found" }

# 2) Build backend (force JAVA_HOME=JDK17 so user-level JDK11 cannot break the build)
Step "backend: mvn clean package (JAVA_HOME=$Jdk17Home)"
if (-not $BackendDir) { throw "BackendDir is empty, check CONFIG block" }
$pomPath = Join-Path $BackendDir "pom.xml"
if (-not (Test-Path $pomPath)) {
  throw "pom.xml not found: $pomPath - BackendDir must point to the module dir that contains pom.xml"
}
Step "backend dir: $BackendDir"
$env:JAVA_HOME = $Jdk17Home
Push-Location $BackendDir
try { mvn clean package -DskipTests } finally { Pop-Location }
$War = Join-Path $BackendDir "target/snapshot.war"
if (-not (Test-Path $War)) { throw "backend build failed: $War not found" }

# 3) Upload frontend dist -> webapps/dd
# NOTE: do NOT pipe tar output into ssh. Windows PowerShell 5.1 treats native
# stdout as TEXT and corrupts binary (gzip) streams -> "stdin: not in gzip format".
# Instead: create a tar.gz file locally, scp it, extract on the server.
Step "upload frontend to ${ServerUser}@${ServerHost}:$WebappsDir/dd"
$tgz = Join-Path $env:TEMP "dd-dist.tar.gz"
tar -czf "$tgz" -C "$FrontendDir/dist" .
if (-not (Test-Path $tgz)) { throw "failed to create $tgz" }
scp -o StrictHostKeyChecking=accept-new -o BatchMode=yes -P $SshPort "$tgz" "${ServerUser}@${ServerHost}:/tmp/dd-dist.tar.gz"
ssh -o StrictHostKeyChecking=accept-new -o BatchMode=yes -p $SshPort "${ServerUser}@${ServerHost}" "rm -rf $WebappsDir/dd && mkdir -p $WebappsDir/dd && tar -xzf /tmp/dd-dist.tar.gz -C $WebappsDir/dd && rm -f /tmp/dd-dist.tar.gz"
Remove-Item "$tgz" -ErrorAction SilentlyContinue

# 4) Upload backend war -> webapps/snapshot.war (best-effort clean of old exploded dir;
#    Tomcat autoDeploy will remove/re-expand it itself if tiptop lacks permission)
Step "upload war to ${ServerUser}@${ServerHost}:$WebappsDir/snapshot.war"
ssh -o StrictHostKeyChecking=accept-new -o BatchMode=yes -p $SshPort "${ServerUser}@${ServerHost}" "rm -rf $WebappsDir/snapshot $WebappsDir/snapshot.war 2>/dev/null; exit 0"
scp -o StrictHostKeyChecking=accept-new -o BatchMode=yes -P $SshPort "$War" "${ServerUser}@${ServerHost}:$WebappsDir/snapshot.war"

# 5) Restart Tomcat if configured
if ($TomcatRestartCmd) {
  Step "restart Tomcat: $TomcatRestartCmd"
  ssh -o StrictHostKeyChecking=accept-new -o BatchMode=yes -p $SshPort "${ServerUser}@${ServerHost}" $TomcatRestartCmd
}

Step "DEPLOY DONE. Open http://${ServerHost}:85/dd/"
