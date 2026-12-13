package de.volab.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.volab.app.speech.AnswerListener
import de.volab.app.speech.SpeechInput
import de.volab.app.tts.Speaker
import de.volab.app.tts.TtsManager

@Module
@InstallIn(SingletonComponent::class)
abstract class VoiceModule {
    @Binds
    abstract fun bindSpeaker(impl: TtsManager): Speaker

    @Binds
    abstract fun bindListener(impl: SpeechInput): AnswerListener
}
