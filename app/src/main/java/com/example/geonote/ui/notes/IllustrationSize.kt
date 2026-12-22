package com.example.geonote.ui.notes

// Günlüğüm'deki anı defteri görselinin yüksekliği: listenin altında kalan boşluğu doldurur,
// en fazla maxHeight olur; boşluk azaldıkça küçülür ama minHeight'ın altına inmez (hiç kaybolmaz).
fun illustrationHeight(freeSpace: Int, minHeight: Int, maxHeight: Int): Int =
    freeSpace.coerceIn(minHeight, maxHeight)
