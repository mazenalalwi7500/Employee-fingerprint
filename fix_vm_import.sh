sed -i '/import com.example.LocationManagerUtils/d' app/src/main/java/com/example/viewmodel/MainViewModel.kt
sed -i '3a import com.example.LocationManagerUtils' app/src/main/java/com/example/viewmodel/MainViewModel.kt
