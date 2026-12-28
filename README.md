# Beat the Machine

A line stops in the middle. Draw what happens next, and play against four foundation models for time series, from Datadog, Mistral AI, Amazon and Google. They see exactly the history that you see (on a phone, more of it than fits). Then the truth comes in, hour by hour, and the board shows who was closest.

![One round: the yellow line against four models, and the truth in white](media/round.jpg)

Behind the last button, 1,115 real drugstores get a new forecast for the next four weeks, every day of a year and a half, graded against what they really sold. Watch what Christmas does to them.

![1,115 shops, each with its forecast, and one of them up close](media/shops.jpg)

With an audience, everybody plays the same round on their phone. The big screen shows all the lines, and "The room", which is the middle of them, plays against the models too.

It is all Java, in one process. [jitCast](https://github.com/beestream-ai/jitCast) runs the models on the GPU, a [TornadoVM](https://github.com/beehive-lab/TornadoVM) kernel grades the shops, and a [Quarkus](https://quarkus.io) server puts it on a page.

![After a round: the drawings of the room, the forecasts of the models, and what really came](media/room.jpg)

The room in this picture is simulated.

## Run it

With [JBang](https://www.jbang.dev), without cloning anything:

```bash
jbang beat@kotselidis/beat-the-machine
```

Or from a clone:

```bash
git clone https://github.com/kotselidis/beat-the-machine && cd beat-the-machine
jbang beat
```

When it is ready, the terminal says so: open http://localhost:8110. JBang fetches JDK 25 if you do not have it, and TornadoVM comes from Maven Central; there is no SDK to install.

To end it, close the page: a few seconds later the server stops too. Phones do not count, so keep the page open on the computer. Ctrl+C in the terminal works as well, and `KEEP=true` keeps the server running without a page.

The first start downloads the models and the recordings, 1.26 GB, from Hugging Face into `~/.cache/beat-the-machine`. If that is interrupted, the next start goes on from there. Later starts take a few seconds and need no network.

`PORT` changes the port, `STORE` the folder for the downloads, and `GPU_MEMORY` how much memory the GPU may use (8GB).

### With an audience

```bash
jbang beat@kotselidis/beat-the-machine --audience
```

Choose "With the room" on the big screen. Phones on the same network scan the code, or type the address below it. A round takes up to 40 seconds, and ends early when everybody has locked in.

- The browser on this computer runs the show. Everybody else on the network reaches only the page to join, and what it needs; see [Gate](src/main/java/demo/beat/Gate.java). The connection is not encrypted.
- If the code shows the wrong address: `ADDRESS=192.168.1.5 jbang beat@kotselidis/beat-the-machine --audience`.
- Many conference networks do not let devices talk to each other. Try it there beforehand, or bring your own router or hotspot. macOS may ask whether Java may accept connections.
- People choose the name that the big screen shows.
- It was tested with 400 simulated phones on one computer, and not yet with real ones.

### What it needs

A Mac with Apple silicon. It has only been run on an M4 Pro, through Metal. The CUDA driver for Linux and NVIDIA is included and not tested.

### Work on it

```bash
./run.sh
```

It builds with Maven and runs the tests. JDK 25 must be on the `PATH` or in `JAVA_HOME`. The first time, it also builds jitCast, which is not on Maven Central, from its repository.

## Speed

On an Apple M4 Pro with 16 GPU cores:

| | |
|---|---|
| All four models answer a round | about 50 ms |
| A four-week forecast for 1,115 shops, with Toto 2.0 4M | 44 ms |
| Grading them | 0.1 to 0.2 ms |
| Wall, sustained, with everything around it | about 21,800 forecasts a second |

## How it is fair, and how it is not

- The score is the average distance between the line and the truth. For a model, the line is its median forecast; the shaded band should hold 80% of what comes.
- "Same as yesterday" (or "last week") plays too. It needs no model, and sometimes wins.
- The models do not get the title, the dates or the weather. You get the title and the weekdays.
- The recordings are public. The models may have seen some of them in training.

## The code

| | |
|---|---|
| [Grader](src/main/java/demo/beat/Grader.java) | the TornadoVM kernel that grades the shops |
| [Wall](src/main/java/demo/beat/Wall.java) | one day for all shops: forecast, grade, picture for the page |
| [Arena](src/main/java/demo/beat/Arena.java) | the models, and the one thread that talks to the GPU |
| [Room](src/main/java/demo/beat/Room.java) | the round that everybody plays together |
| [Rounds](src/main/java/demo/beat/Rounds.java) | which pieces of the recordings can be played |
| [Store](src/main/java/demo/beat/Store.java) | downloads the models and the recordings, and checks them |
| [BeatTheMachine](BeatTheMachine.java) | what JBang needs to know |

## Where the models and recordings come from

None of them are in this repository. Each has its own terms, so read them before you do more than play.

- Models: [Toto 2.0](https://huggingface.co/Datadog/Toto-2.0-22m), [Chronos-2](https://huggingface.co/autogluon/chronos-2-small) and [TimesFM 2.5](https://huggingface.co/google/timesfm-2.5-200m-pytorch) are under Apache 2.0. [Timestral](https://huggingface.co/mistralai/Timestral-28M) has a [modified MIT license](https://huggingface.co/mistralai/Timestral-28M/blob/main/LICENSE) that large companies cannot use.
- Recordings: [fev_datasets](https://huggingface.co/datasets/autogluon/fev_datasets), which names the original source of each. It says that they are for research only, unless stated otherwise. The drugstores and the groceries come from Kaggle competitions.
