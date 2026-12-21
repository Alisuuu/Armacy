package com.rk.terminal

import android.app.Activity
import android.content.Context
import android.view.inputmethod.InputMethodManager

/**
 * Fecha o teclado virtual do sistema.
 *
 * O `LocalSoftwareKeyboardController` do Compose só esconde o IME quando o foco atual sai da composicao; quando um
 * dialogo fecha ou a tela muda de modo com um view nativo ainda focado, o teclado fica aberto "do nada". Esta funcao
 * usa a janela da Activity, entao fecha em qualquer situacao.
 */
fun hideSoftKeyboard(context: Context) {
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
    val token = (context as? Activity)?.window?.decorView?.windowToken ?: return
    runCatching { imm.hideSoftInputFromWindow(token, 0) }
}
