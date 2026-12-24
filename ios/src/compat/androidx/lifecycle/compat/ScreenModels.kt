package androidx.lifecycle.compat

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.alananasss.kittytune.KittyTuneApp
import kotlin.reflect.KClass

/** How to make each screen's model, written at build time: Android finds the constructor by reflection. */
internal val screenModels = HashMap<KClass<*>, (Application) -> ViewModel>()
fun registerScreenModel(type: KClass<*>, create: (Application) -> ViewModel) { screenModels[type] = create }

@PublishedApi
internal object ScreenModels : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: KClass<T>, extras: CreationExtras): T =
        (screenModels[modelClass] ?: error("${modelClass.qualifiedName} takes more than the application: give it a factory"))(KittyTuneApp.instance) as T
}

/** The library's viewModel(), which on iOS makes nothing without a factory. */
@Composable
inline fun <reified T : ViewModel> viewModel(
    owner: ViewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current) { "No ViewModelStoreOwner was provided via LocalViewModelStoreOwner" },
    key: String? = null,
    factory: ViewModelProvider.Factory = ScreenModels,
): T = androidx.lifecycle.viewmodel.compose.viewModel(
    T::class, owner, key, factory,
    if (owner is HasDefaultViewModelProviderFactory) owner.defaultViewModelCreationExtras else CreationExtras.Empty,
)
