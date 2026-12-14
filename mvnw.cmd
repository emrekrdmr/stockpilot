@REM ----------------------------------------------------------------------------
@REM Licensed to the Apache Software Foundation (ASF) under one
@REM or more contributor license agreements.  See the NOTICE file
@REM distributed with this work for additional information
@REM regarding copyright ownership.  The ASF licenses this file
@REM to you under the Apache License, Version 2.0 (the
@REM "License"); you may not use this file except in compliance
@REM with the License.  You may obtain a copy of the License at
@REM
@REM    http://www.apache.org/licenses/LICENSE-2.0
@REM
@REM Unless required by applicable law or agreed to in writing,
@REM software distributed under the License is distributed on an
@REM "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
@REM KIND, either express or implied.  See the License for the
@REM specific language governing permissions and limitations
@REM under the License.
@REM ----------------------------------------------------------------------------

@REM ----------------------------------------------------------------------------
@REM Apache Maven Wrapper startup batch script, version 3.3.2
@REM ----------------------------------------------------------------------------

@echo off
setlocal EnableDelayedExpansion

set "MAVEN_BASEDIR=%~dp0"
if "%MAVEN_BASEDIR:~-1%"=="\" set "MAVEN_BASEDIR=%MAVEN_BASEDIR:~0,-1%"

if not defined MAVEN_USER_HOME (
  set "MAVEN_USER_HOME=%USERPROFILE%\.m2"
)
set "MAVEN_WRAPPER_HOME=%MAVEN_USER_HOME%\wrapper"

set "PROPS_FILE=%MAVEN_BASEDIR%\.mvn\wrapper\maven-wrapper.properties"
if not exist "%PROPS_FILE%" (
  echo Error: "%PROPS_FILE%" not found. 1>&2
  exit /b 1
)

for /f "usebackq tokens=1,* delims==" %%A in ("%PROPS_FILE%") do (
  if "%%A"=="distributionUrl" set "DISTRIBUTION_URL=%%B"
)

if not defined DISTRIBUTION_URL (
  echo Error: distributionUrl not found in "%PROPS_FILE%". 1>&2
  exit /b 1
)

for %%F in ("%DISTRIBUTION_URL%") do set "DIST_ZIP=%%~nxF"
set "DIST_NAME=%DIST_ZIP:.zip=%"
set "DIST_DIR=%MAVEN_WRAPPER_HOME%\dists\%DIST_NAME%"
set "MVN_CMD=%DIST_DIR%\bin\mvn.cmd"

if not exist "%MVN_CMD%" (
  echo Downloading %DISTRIBUTION_URL%...
  if not exist "%DIST_DIR%" mkdir "%DIST_DIR%"
  set "TMP_ZIP=%DIST_DIR%\%DIST_ZIP%"
  powershell -NoProfile -ExecutionPolicy Bypass -Command ^
    "[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; " ^
    "Invoke-WebRequest -Uri '%DISTRIBUTION_URL%' -OutFile '!TMP_ZIP!' -UseBasicParsing; " ^
    "Expand-Archive -Path '!TMP_ZIP!' -DestinationPath '%DIST_DIR%' -Force; " ^
    "Remove-Item -Path '!TMP_ZIP!' -Force"
  if errorlevel 1 (
    echo Error: Failed to download or extract Maven. 1>&2
    exit /b 1
  )
  set "FOLDER_NAME=%DIST_NAME:-bin=%"
  if exist "%DIST_DIR%\!FOLDER_NAME!\bin\mvn.cmd" (
    xcopy "%DIST_DIR%\!FOLDER_NAME!\*" "%DIST_DIR%\" /E /I /Y /Q >nul
    rmdir /S /Q "%DIST_DIR%\!FOLDER_NAME!"
  )
)

call "%MVN_CMD%" %*
endlocal
