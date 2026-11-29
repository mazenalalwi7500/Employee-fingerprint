bash patch_main_vm.sh
sed -i 's/import kotlinx.coroutines.launch/import kotlinx.coroutines.launch\nimport kotlinx.coroutines.tasks.await/g' app/src/main/java/com/example/viewmodel/MainViewModel.kt
sed -i 's/kotlinx_coroutines_tasks_await/await/g' app/src/main/java/com/example/viewmodel/MainViewModel.kt
# delete from "private suspend fun" to its closing brace
sed -i '/private suspend fun <T> com.google.android.gms.tasks.Task<T>.await(): T {/,/}/d' app/src/main/java/com/example/viewmodel/MainViewModel.kt
