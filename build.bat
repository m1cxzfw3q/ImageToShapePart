@echo off
javac -cp "E:\Desktop\ImageToShapePart" -d E:\Desktop\ImageToShapePart\temp E:\Desktop\ImageToShapePart\*.java

cd temp
jar cfm ..\build\ImageToShapePart.jar ..\MANIFEST.MF *
cd ..