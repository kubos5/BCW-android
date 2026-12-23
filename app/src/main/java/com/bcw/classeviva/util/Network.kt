package com.bcw.classeviva.util

import android.content.Context
import android.net.ConnectivityManager

/** La connessione ha un limite di dati (rete mobile, hotspot): i file grandi aspettano il Wi-Fi. */
fun isMetered(context: Context): Boolean = context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
