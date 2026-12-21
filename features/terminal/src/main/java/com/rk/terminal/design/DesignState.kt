package com.rk.terminal.design

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/** Os três modos da aba Visual Designer. Todos operam sobre o MESMO arquivo. */
enum class DesignMode {
    /** Selecionar componentes na prévia e editar propriedades no inspetor. */
    DESIGN,

    /** Editar o XML bruto (grava direto no arquivo). */
    CODE,

    /** Só visualizar a prévia renderizada. */
    PREVIEW,
}

/**
 * Estado global da aba Visual Designer.
 *
 * Vive fora da composição para sobreviver a trocas de aba (o terminal continua existindo por baixo) e para que o ribbon
 * contextual consiga acionar ações (trocar modo, recarregar prévia) sem empilhar callbacks.
 */
object DesignState {
    /** Layout XML atualmente aberto no designer. */
    var currentFile by mutableStateOf<File?>(null)

    /** Modo ativo (Design / Código / Prévia). */
    var mode by mutableStateOf(DesignMode.DESIGN)

    /** Incrementa para forçar o recarregamento da prévia (botão "Atualizar"). */
    var reloadTick by mutableIntStateOf(0)

    /** Id do nó selecionado na árvore/na prévia (identidade estável por caminho). */
    var selectedPath by mutableStateOf<String?>(null)

    /** Indica que o arquivo mudou por fora (FileObserver) e precisa recarregar. */
    var externalChangeTick by mutableIntStateOf(0)

    fun select(path: String?) {
        selectedPath = path
    }

    fun clearSelection() {
        selectedPath = null
    }
}
