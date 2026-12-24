/*
 * Copyright (c) 2026, RuneLite contributors
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.hiscore;

import com.google.gson.Gson;
import com.google.inject.Guice;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import org.junit.Test;

public class HiscoreClientTest
{
	private static HiscoreResult lookup(int code, String body) throws Exception
	{
		OkHttpClient okHttpClient = new OkHttpClient.Builder()
			.addInterceptor(chain -> new Response.Builder()
				.request(chain.request())
				.protocol(Protocol.HTTP_1_1)
				.code(code)
				.message("")
				.body(ResponseBody.create(MediaType.get("application/json"), body))
				.build())
			.build();

		HiscoreClient hiscoreClient = Guice.createInjector(binder ->
		{
			binder.bind(OkHttpClient.class).toInstance(okHttpClient);
			binder.bind(Gson.class).toInstance(new Gson());
		}).getInstance(HiscoreClient.class);

		return hiscoreClient.lookupAsync("Zezima", HiscoreEndpoint.NORMAL).get(5, TimeUnit.SECONDS);
	}

	@Test
	public void testLookupAsync() throws Exception
	{
		HiscoreResult result = lookup(200, "{\"skills\":[{\"name\":\"Attack\",\"rank\":1,\"level\":99,\"xp\":200000000}],\"activities\":[]}");
		assertEquals(99, result.getSkill(HiscoreSkill.ATTACK).getLevel());
	}

	@Test
	public void testLookupAsyncNotFound() throws Exception
	{
		assertNull(lookup(404, ""));
	}

	@Test
	public void testLookupAsyncServerError() throws Exception
	{
		assertLookupFails(503, "");
	}

	@Test
	public void testLookupAsyncBadResponse() throws Exception
	{
		assertLookupFails(200, "<html>");
	}

	private static void assertLookupFails(int code, String body) throws Exception
	{
		try
		{
			lookup(code, body);
			fail("lookup did not fail");
		}
		catch (ExecutionException ex)
		{
			assertTrue(ex.getCause() instanceof IOException);
		}
	}
}
