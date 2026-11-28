package com.rechnung.mobile
import android.os.Bundle
import com.getcapacitor.BridgeActivity
class MainActivity:BridgeActivity(){override fun onCreate(savedInstanceState:Bundle?){registerPlugin(RechnungFolderPlugin::class.java);super.onCreate(savedInstanceState)}}