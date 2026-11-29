package com.nice.mm.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.nice.mm.SettingsModel
import com.nice.mm.contacts.PaymentContact

/** Only composed rows request images; leaving a row detaches its callback. */
@Composable
internal fun PaymentContactAvatar(
    model: SettingsModel,
    contact: PaymentContact,
    account: String = model.paymentContactsAccount,
) {
    var image by remember(model, account, contact.id, contact.avatar) { mutableStateOf<android.graphics.Bitmap?>(null) }
    DisposableEffect(model, account, contact.id, contact.avatar) {
        val cancel = model.loadContactAvatar(contact, account) { image = it }
        onDispose { cancel() }
    }
    Box(Modifier.padding(end = 12.dp).size(40.dp).clip(CircleShape)
        .background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        val bitmap = image
        if (bitmap != null) Image(bitmap.asImageBitmap(), contentDescription = null,
            modifier = Modifier.size(40.dp), contentScale = ContentScale.Crop)
        else Text(if (contact.group) "群" else contact.name.take(1), color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}
