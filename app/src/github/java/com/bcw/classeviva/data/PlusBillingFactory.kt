package com.bcw.classeviva.data

import android.content.Context

/** Nella build GitHub è tutto sbloccato: il negozio è finto e serve solo alle prove del menu di debug. */
@Suppress("UNUSED_PARAMETER")
fun createPlusBilling(context: Context, onOwnership: (PlusOwnership) -> Unit): PlusBilling = SimulatedBilling(onOwnership)
