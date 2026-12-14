#!/bin/sh
# ----------------------------------------------------------------------------
# Licensed to the Apache Software Foundation (ASF) under one
# or more contributor license agreements.  See the NOTICE file
# distributed with this work for additional information
# regarding copyright ownership.  The ASF licenses this file
# to you under the Apache License, Version 2.0 (the
# "License"); you may not use this file except in compliance
# with the License.  You may obtain a copy of the License at
#
#    http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing,
# software distributed under the License is distributed on an
# "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
# KIND, either express or implied.  See the License for the
# specific language governing permissions and limitations
# under the License.
# ----------------------------------------------------------------------------

# ----------------------------------------------------------------------------
# Apache Maven Wrapper startup batch script, version 3.3.2
#
# Optional ENV vars
# -----------------
#   JAVA_HOME - location of a JDK home dir, used to determine the java command
#   MAVEN_BASEDIR - location of the Maven project, defaults to current dir
#   MAVEN_USER_HOME - location of the Maven user home, defaults to ~/.m2
#   MVNW_REPOURL - repo url base for downloading Maven distribution
#   MVNW_USERNAME - username for basic auth
#   MVNW_PASSWORD - password for basic auth
#   MVNW_VERBOSE - set to true for verbose output
# ----------------------------------------------------------------------------

set -e

if [ -n "$MAVEN_USER_HOME" ]; then
  MAVEN_WRAPPER_HOME="$MAVEN_USER_HOME/wrapper"
else
  MAVEN_WRAPPER_HOME="$HOME/.m2/wrapper"
fi

if [ -z "$MAVEN_BASEDIR" ]; then
  MAVEN_BASEDIR="$(cd "$(dirname "$0")" && pwd)"
fi

PROPS_FILE="$MAVEN_BASEDIR/.mvn/wrapper/maven-wrapper.properties"
if [ ! -f "$PROPS_FILE" ]; then
  echo "Error: $PROPS_FILE not found." >&2
  exit 1
fi

distributionUrl=$(grep '^distributionUrl=' "$PROPS_FILE" | cut -d'=' -f2- | tr -d '\r')
if [ -n "$MVNW_REPOURL" ]; then
  distributionUrl="$MVNW_REPOURL/org/apache/maven/apache-maven/$(basename "$distributionUrl" | sed 's/apache-maven-\(.*\)-bin.zip/\1/')/$(basename "$distributionUrl")"
fi

dist_name=$(basename "$distributionUrl" .zip)
dist_dir="$MAVEN_WRAPPER_HOME/dists/$dist_name"
mvn_bin="$dist_dir/bin/mvn"

if [ ! -x "$mvn_bin" ]; then
  mkdir -p "$dist_dir"
  tmp_zip="$dist_dir/$dist_name.zip"
  echo "Downloading $distributionUrl..."
  if command -v curl >/dev/null 2>&1; then
    curl -fsSL "$distributionUrl" -o "$tmp_zip"
  elif command -v wget >/dev/null 2>&1; then
    wget -q "$distributionUrl" -O "$tmp_zip"
  else
    echo "Error: Neither curl nor wget is available to download Maven." >&2
    exit 1
  fi
  unzip -q "$tmp_zip" -d "$dist_dir"
  folder_name=$(echo "$dist_name" | sed 's/-bin$//')
  if [ -d "$dist_dir/$folder_name" ]; then
    mv "$dist_dir/$folder_name"/* "$dist_dir/" 2>/dev/null || true
    rmdir "$dist_dir/$folder_name" 2>/dev/null || true
  fi
  rm -f "$tmp_zip"
  chmod +x "$mvn_bin"
fi

exec "$mvn_bin" "$@"
