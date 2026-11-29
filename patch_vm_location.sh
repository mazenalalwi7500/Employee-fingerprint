sed -i 's/fun updateDeviceLocation/fun updateDeviceLocationFromRealGPS/g' app/src/main/java/com/example/viewmodel/MainViewModel.kt
sed -i 's/fun toggleMockLocationSimulation() {//g' app/src/main/java/com/example/viewmodel/MainViewModel.kt
sed -i 's/_isMockLocationDetected.value = !_isMockLocationDetected.value//g' app/src/main/java/com/example/viewmodel/MainViewModel.kt
sed -i 's/fun randomizeGpsDistance() {//g' app/src/main/java/com/example/viewmodel/MainViewModel.kt
sed -i 's/_simulatedDistanceMeters.value = (10..500).random()//g' app/src/main/java/com/example/viewmodel/MainViewModel.kt
