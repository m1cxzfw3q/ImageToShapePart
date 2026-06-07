@echo off
setlocal

:: 获取脚本所在目录
set SCRIPT_DIR=%~dp0
:: 去掉末尾的反斜杠
if "%SCRIPT_DIR:~-1%"=="\" set SCRIPT_DIR=%SCRIPT_DIR:~0,-1%

:: 设置临时目录和输出目录
set TEMP_DIR=%SCRIPT_DIR%\temp
set BUILD_DIR=%SCRIPT_DIR%\build

:: 创建必要的目录
if not exist "%TEMP_DIR%" mkdir "%TEMP_DIR%"
if not exist "%BUILD_DIR%" mkdir "%BUILD_DIR%"

:: 编译 Java 文件（假设 .java 文件在脚本同级目录）
javac -cp "%SCRIPT_DIR%" -d "%TEMP_DIR%" "%SCRIPT_DIR%\ImageToShapePart.java"

:: 检查编译是否成功
if errorlevel 1 (
    echo 编译失败！
    pause
    exit /b 1
)

:: 打包 JAR 文件（清单文件也在脚本同级目录）
cd /d "%TEMP_DIR%"
jar cfm "%BUILD_DIR%\ImageToShapePart.jar" "%SCRIPT_DIR%\MANIFEST.MF" *
cd /d "%SCRIPT_DIR%"

:: 可选：删除临时文件（如果需要保留中间结果可注释）
:: rmdir /s /q "%TEMP_DIR%"

echo 构建成功！JAR 文件位于：%BUILD_DIR%\ImageToShapePart.jar
pause