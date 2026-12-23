package dev.martinvergara.pizarra.launch

import android.app.Activity
import android.os.Build
import androidx.annotation.RequiresApi
import dev.martinvergara.pizarra.R
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.settings.Paper
import dev.martinvergara.pizarra.settings.ThemeMode

/** The next start opens on the color of the chosen paper instead of flashing another one. */
object SplashPaper {
    fun apply(activity: Activity, settings: AppSettings) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) activity.splashScreen.setSplashScreenTheme(theme(settings))
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun theme(s: AppSettings): Int = when (s.themeMode) {
        ThemeMode.Light -> paper(s.dayPaper)
        ThemeMode.Dark -> paper(s.nightPaper)
        ThemeMode.System -> when (s.dayPaper to s.nightPaper) {
            Paper.White to Paper.Night -> R.style.Theme_Inkvault_Starting_WhiteNight
            Paper.White to Paper.Blueprint -> R.style.Theme_Inkvault_Starting_WhiteBlueprint
            Paper.White to Paper.Slate -> R.style.Theme_Inkvault_Starting_WhiteSlate
            Paper.Bone to Paper.Night -> R.style.Theme_Inkvault_Starting_BoneNight
            Paper.Bone to Paper.Blueprint -> R.style.Theme_Inkvault_Starting_BoneBlueprint
            Paper.Bone to Paper.Slate -> R.style.Theme_Inkvault_Starting_BoneSlate
            Paper.Mist to Paper.Night -> R.style.Theme_Inkvault_Starting_MistNight
            Paper.Mist to Paper.Blueprint -> R.style.Theme_Inkvault_Starting_MistBlueprint
            Paper.Mist to Paper.Slate -> R.style.Theme_Inkvault_Starting_MistSlate
            else -> R.style.Theme_Inkvault_Starting
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun paper(p: Paper): Int = when (p) {
        Paper.White -> R.style.Theme_Inkvault_Starting_White
        Paper.Bone -> R.style.Theme_Inkvault_Starting_Bone
        Paper.Mist -> R.style.Theme_Inkvault_Starting_Mist
        Paper.Night -> R.style.Theme_Inkvault_Starting_Night
        Paper.Blueprint -> R.style.Theme_Inkvault_Starting_Blueprint
        Paper.Slate -> R.style.Theme_Inkvault_Starting_Slate
    }
}
