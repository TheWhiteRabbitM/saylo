package io.paritytech.polkadotapp.feature_chats_impl.presentation.search.scan

import android.content.Context
import android.widget.Toast
import dagger.hilt.android.qualifiers.ApplicationContext
import io.paritytech.polkadotapp.common.data.memory.ComputationalScope
import io.paritytech.polkadotapp.feature_chats_impl.domain.security.SayLoScannedCodeUseCase
import io.paritytech.polkadotapp.feature_scan_api.domain.PostParseAction
import io.paritytech.polkadotapp.feature_scan_api.domain.ScanContentParser
import javax.inject.Inject
import io.paritytech.polkadotapp.common.R as RCommon

class SecurityCodeScanContentParser @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val scannedCode: SayLoScannedCodeUseCase,
) : ScanContentParser {
    override suspend fun canHandle(content: String): Boolean = scannedCode.isSecurityCode(content)

    context(scope: ComputationalScope)
    override suspend fun handle(content: String): Result<PostParseAction> = scannedCode.verify(content).map { matches ->
        val message = if (matches) RCommon.string.security_check_scan_match else RCommon.string.security_check_scan_mismatch
        PostParseAction.BackAndThen { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
    }
}
