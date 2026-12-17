#pragma once

#include "sound/SoundHandler.h"
#include <SLES/OpenSLES.h>
#include <SLES/OpenSLES_Android.h>
#include <atomic>
#include <vector>

class CSH_OpenSL : public CSoundHandler
{
public:
	CSH_OpenSL();
	virtual ~CSH_OpenSL();

	static CSoundHandler* HandlerFactory();

	void Reset() override;
	void Write(int16*, unsigned int, unsigned int) override;
	bool HasFreeBuffers() override;
	void RecycleBuffers() override;

private:
	// How many chunks may sit in the OpenSL queue at once. This is the slack
	// the output has: if the emulation thread stalls (shader compilation, GC,
	// scheduler), the queue keeps feeding the speaker until it runs dry.
	enum
	{
		BUFFER_COUNT = 16,
	};

	void CreateOutputMix();
	void CreateAudioPlayer();

	static void QueueCallback(SLAndroidSimpleBufferQueueItf, void*);
	void QueueCallbackImpl();

	SLObjectItf m_engineObject = nullptr;
	SLEngineItf m_engine = nullptr;

	SLObjectItf m_outputMixObject = nullptr;

	SLObjectItf m_playerObject = nullptr;
	SLPlayItf m_playerPlay = nullptr;
	SLAndroidSimpleBufferQueueItf m_playerQueue = nullptr;

	// One private copy per queue slot. OpenSL keeps the pointer we hand it
	// until that chunk has been played, so handing it the same memory twice
	// would let the emulation thread overwrite audio that is still queued.
	std::vector<int16> m_buffers[BUFFER_COUNT];
	uint32 m_nextBuffer = 0;

	// Touched by both the emulation thread (Write) and the OpenSL thread
	// (callback), so it must be atomic — a plain counter loses updates and
	// ends up starving the queue.
	std::atomic<uint32> m_bufferCount { BUFFER_COUNT };
};
