@echo off
rem Starts FREVO; builds it first if necessary. Needs a JDK (17 or newer).
setlocal
set "DIR=%~dp0"
if exist "%DIR%target\classes\frevo\cli\Main.class" goto run

echo Building FREVO ...
pushd "%DIR%" || exit /b 1
where mvn >nul 2>nul
if errorlevel 1 goto javac
call mvn -q -B package -DskipTests
goto built

:javac
if not exist target\classes mkdir target\classes
rem javac splits the lines of an @file at spaces, so list the sources relative to DIR
type nul > target\sources.txt
for /r src\main\java %%f in (*.java) do (
	set "F=%%f"
	setlocal enabledelayedexpansion
	>> target\sources.txt echo src\main\java\!F:*\src\main\java\=!
	endlocal
)
javac --release 17 -encoding UTF-8 -d target\classes @target\sources.txt
if errorlevel 1 goto built
xcopy /s /y /q src\main\resources\* target\classes\ >nul

:built
if errorlevel 1 (
	popd
	echo Building FREVO failed. >&2
	exit /b 1
)
popd

:run
rem FREVO_CLASSPATH: more classes or jars, for components of your own
java -cp "%DIR%target\classes;%FREVO_CLASSPATH%" frevo.cli.Main %*
