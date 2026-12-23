package coil.compose

import androidx.compose.ui.graphics.painter.Painter
import coil.request.ErrorResult
import coil.request.SuccessResult

class AsyncImagePainter private constructor() {
    sealed class State {
        abstract val painter: Painter?
        class Loading(override val painter: Painter?) : State()
        class Success(override val painter: Painter, val result: SuccessResult) : State()
        class Error(override val painter: Painter?, val result: ErrorResult) : State()
    }
}
