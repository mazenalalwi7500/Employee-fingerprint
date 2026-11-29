sed -i '/private val _password/d' app/src/main/java/com/example/viewmodel/AuthViewModel.kt
sed -i '/val password: StateFlow<String>/d' app/src/main/java/com/example/viewmodel/AuthViewModel.kt
sed -i '/fun onPasswordChange/,+2d' app/src/main/java/com/example/viewmodel/AuthViewModel.kt
sed -i 's/val pass = _password.value/val pass = code/' app/src/main/java/com/example/viewmodel/AuthViewModel.kt
sed -i '/if (pass.isBlank()) {/,+3d' app/src/main/java/com/example/viewmodel/AuthViewModel.kt
sed -i 's/"كلمة المرور غير صحيحة"/"كود المؤسسة غير صحيح"/g' app/src/main/java/com/example/viewmodel/AuthViewModel.kt
