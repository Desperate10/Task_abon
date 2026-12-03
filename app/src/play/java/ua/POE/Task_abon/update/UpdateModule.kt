package ua.POE.Task_abon.update

import android.app.Activity
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** The Play build: Google Play installs updates itself, the app never offers one. */
@Singleton
class PlayAppUpdater @Inject constructor() : AppUpdater {
    override val state: StateFlow<UpdateState?> = MutableStateFlow(null)
    override fun check(force: Boolean) {}
    override fun proceed(activity: Activity) {}
    override fun dismiss() {}
}

@Module
@InstallIn(SingletonComponent::class)
abstract class UpdateModule {
    @Binds
    abstract fun bindAppUpdater(updater: PlayAppUpdater): AppUpdater
}
