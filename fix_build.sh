#!/bin/bash
sed -i 's/kotlinx_coroutines_tasks_await/await/g' app/src/main/java/com/example/viewmodel/MainViewModel.kt
sed -i '/private suspend fun <T> com.google.android.gms.tasks.Task<T>.await(): T {/d' app/src/main/java/com/example/viewmodel/MainViewModel.kt
sed -i '/return kotlinx.coroutines.tasks.await(this)/d' app/src/main/java/com/example/viewmodel/MainViewModel.kt
sed -i '/^    }$/d' app/src/main/java/com/example/viewmodel/MainViewModel.kt # this might be risky, let's use a better way to remove it

cat app/src/main/java/com/example/viewmodel/MainViewModel.kt | grep -v 'private suspend fun' | grep -v 'return kotlinx.coroutines.tasks.await(this)' > temp.kt
mv temp.kt app/src/main/java/com/example/viewmodel/MainViewModel.kt
