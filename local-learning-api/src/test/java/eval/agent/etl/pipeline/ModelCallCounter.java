package eval.agent.etl.pipeline;

import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.listener.ChatModelRequestContext;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.concurrent.atomic.AtomicInteger;

@ApplicationScoped
public class ModelCallCounter implements ChatModelListener {

    private final AtomicInteger calls = new AtomicInteger();

    @Override
    public void onRequest(ChatModelRequestContext requestContext) {
        calls.incrementAndGet();
    }

    public int calls() {
        return calls.get();
    }
}
