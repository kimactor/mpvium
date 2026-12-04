package app.aryan447.mpvium.ui.jav

import androidx.annotation.StringRes
import app.aryan447.mpvium.R
import app.aryan447.mpvium.domain.jav.JavEntityKind

@StringRes
fun JavEntityKind.labelRes(): Int = when (this) {
  JavEntityKind.STUDIO -> R.string.jav_library_studio
  JavEntityKind.LABEL -> R.string.jav_library_label
  JavEntityKind.SERIES -> R.string.jav_library_series
  JavEntityKind.DIRECTOR -> R.string.jav_library_director
  JavEntityKind.GENRE -> R.string.jav_library_genres
}
