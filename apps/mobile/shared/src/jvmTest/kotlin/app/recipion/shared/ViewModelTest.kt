package app.recipion.shared

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

class ViewModelTestScope {
    internal val viewModels = mutableListOf<ViewModel>()

    // テストの終わりに、残った処理を止めて待つ。
    fun <T : ViewModel> T.tracked(): T = also { viewModels += it }
}

@OptIn(ExperimentalCoroutinesApi::class)
fun runViewModelTest(test: suspend ViewModelTestScope.() -> Unit) = runTest {
    val scope = ViewModelTestScope()

    Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
    try {
        scope.test()
    } finally {
        // 残った処理が、DB を閉じたあとや、Main を戻したあとに動くと、次のテストが失敗する。
        scope.viewModels.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() }
        Dispatchers.resetMain()
    }
}
